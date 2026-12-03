package com.example.productservice;

import java.time.Duration;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.util.Assert;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.Message;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "app.sqs.consumer-enabled", havingValue = "true")
class SqsProductEventConsumer {
    private static final Logger log = LoggerFactory.getLogger(SqsProductEventConsumer.class);

    private final JsonMapper jsonMapper;
    private final String queueUrl;
    private final SqsClient sqs;

    SqsProductEventConsumer(JsonMapper jsonMapper, @Value("${app.sqs.queue-url}") String queueUrl,
            @Value("${app.sqs.region}") String region) {
        Assert.hasText(queueUrl, "SQS_QUEUE_URL is required when the SQS consumer is enabled");
        this.jsonMapper = jsonMapper;
        this.queueUrl = queueUrl;
        this.sqs = SqsClient.builder()
                .region(Region.of(region))
                .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(15)))
                .build();
    }

    @Scheduled(fixedDelay = 5_000)
    void poll() {
        try {
            var response = sqs.receiveMessage(request -> request.queueUrl(queueUrl)
                    .maxNumberOfMessages(1).waitTimeSeconds(10));
            for (Message message : response.messages()) {
                processAndAcknowledge(message);
            }
        } catch (SdkException ex) {
            log.error("Could not receive messages from the product events queue", ex);
        }
    }

    private void processAndAcknowledge(Message message) {
        ProductUpdated event;
        try {
            event = jsonMapper.readValue(message.body(), ProductUpdated.class);
        } catch (JacksonException ex) {
            log.warn("Invalid event JSON in SQS message {}. Leaving it for retry or DLQ.", message.messageId());
            return;
        }

        if (event == null || !"ProductUpdated".equals(event.eventType()) || event.eventId() == null
                || event.productId() <= 0 || event.name() == null || event.price() == null) {
            log.warn("Invalid ProductUpdated event in SQS message {}. Leaving it for retry or DLQ.",
                    message.messageId());
            return;
        }

        // Logging is the consumer's work for this lab. It is safe to repeat on redelivery.
        log.info("Processed ProductUpdated event {} for product {} with price {}",
                event.eventId(), event.productId(), event.price());

        try {
            sqs.deleteMessage(request -> request.queueUrl(queueUrl).receiptHandle(message.receiptHandle()));
            log.info("Acknowledged SQS message {}", message.messageId());
        } catch (SdkException ex) {
            log.error("Could not acknowledge SQS message {}", message.messageId(), ex);
        }
    }

    @PreDestroy
    void close() {
        sqs.close();
    }
}
