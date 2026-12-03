package com.example.productservice;

import java.time.Duration;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.util.Assert;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

@Component
@ConditionalOnProperty(name = "app.sqs.enabled", havingValue = "true")
class SqsProductEventPublisher {
    private static final Logger log = LoggerFactory.getLogger(SqsProductEventPublisher.class);

    private final JsonMapper jsonMapper;
    private final String queueUrl;
    private final SqsClient sqs;

    SqsProductEventPublisher(JsonMapper jsonMapper, @Value("${app.sqs.queue-url}") String queueUrl,
            @Value("${app.sqs.region}") String region) {
        Assert.hasText(queueUrl, "SQS_QUEUE_URL is required when SQS publishing is enabled");
        this.jsonMapper = jsonMapper;
        this.queueUrl = queueUrl;
        this.sqs = SqsClient.builder()
                .region(Region.of(region))
                .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(5)))
                .build();
    }

    @TransactionalEventListener
    public void publishAfterCommit(ProductUpdated event) {
        try {
            String body = jsonMapper.writeValueAsString(event);
            var response = sqs.sendMessage(request -> request.queueUrl(queueUrl).messageBody(body));
            log.info("Published ProductUpdated event {} for product {} to SQS as message {}",
                    event.eventId(), event.productId(), response.messageId());
        } catch (JacksonException | SdkException ex) {
            log.error("Could not publish ProductUpdated event {} for committed product {}",
                    event.eventId(), event.productId(), ex);
        }
    }

    @PreDestroy
    void close() {
        sqs.close();
    }
}
