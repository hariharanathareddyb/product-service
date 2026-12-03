package com.example.productservice;

import java.time.Duration;

import io.github.resilience4j.circuitbreaker.CallNotPermittedException;
import io.github.resilience4j.circuitbreaker.CircuitBreaker;
import io.github.resilience4j.circuitbreaker.CircuitBreakerConfig;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.Assert;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import software.amazon.awssdk.core.exception.SdkClientException;
import software.amazon.awssdk.core.exception.SdkException;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sqs.SqsClient;
import software.amazon.awssdk.services.sqs.model.QueueAttributeName;

@RestController
@ConditionalOnProperty(name = {"app.security.enabled", "app.sqs.status-enabled"}, havingValue = "true")
class ProductEventsStatusController {
    private static final Logger log = LoggerFactory.getLogger(ProductEventsStatusController.class);
    private final CircuitBreaker breaker = CircuitBreaker.of("sqs-queue-status", CircuitBreakerConfig.custom()
            .slidingWindowSize(3)
            .minimumNumberOfCalls(3)
            .failureRateThreshold(50)
            .waitDurationInOpenState(Duration.ofSeconds(30))
            .permittedNumberOfCallsInHalfOpenState(1)
            .recordExceptions(SdkException.class)
            .build());
    private final SqsClient sqs;
    private final String queueUrl;
    private final boolean simulationEnabled;

    ProductEventsStatusController(@Value("${app.sqs.queue-url}") String queueUrl,
            @Value("${app.sqs.region}") String region,
            @Value("${app.sqs.status-simulation-enabled:false}") boolean simulationEnabled) {
        Assert.hasText(queueUrl, "SQS_QUEUE_URL is required when SQS status is enabled");
        this.queueUrl = queueUrl;
        this.simulationEnabled = simulationEnabled;
        this.sqs = SqsClient.builder().region(Region.of(region))
                .overrideConfiguration(config -> config.apiCallTimeout(Duration.ofSeconds(3)))
                .build();
        breaker.getEventPublisher().onStateTransition(event -> log.info("SQS status breaker: {}",
                event.getStateTransition()));
    }

    @GetMapping("/api/product-events/status")
    ResponseEntity<QueueStatus> status(@RequestParam(defaultValue = "false") boolean simulateFailure) {
        if (simulateFailure && !simulationEnabled) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Failure simulation is available only in the local lab");
        }

        try {
            long approximateMessages = breaker.executeSupplier(() -> readQueueDepth(simulateFailure));
            return ResponseEntity.ok(new QueueStatus("AVAILABLE", breaker.getState().name(), approximateMessages));
        } catch (CallNotPermittedException ex) {
            return unavailable("CIRCUIT_OPEN");
        } catch (SdkException ex) {
            log.warn("SQS queue status call failed", ex);
            return unavailable("SQS_UNAVAILABLE");
        }
    }

    private long readQueueDepth(boolean simulateFailure) {
        if (simulateFailure) {
            throw SdkClientException.create("Simulated SQS status failure for the local practice lab");
        }
        var response = sqs.getQueueAttributes(request -> request.queueUrl(queueUrl)
                .attributeNames(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES));
        String count = response.attributes().get(QueueAttributeName.APPROXIMATE_NUMBER_OF_MESSAGES);
        if (count == null) {
            throw SdkClientException.create("SQS did not return ApproximateNumberOfMessages");
        }
        return Long.parseLong(count);
    }

    private ResponseEntity<QueueStatus> unavailable(String status) {
        return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(new QueueStatus(status, breaker.getState().name(), null));
    }

    @PreDestroy
    void close() {
        sqs.close();
    }

    record QueueStatus(String status, String circuitState, Long approximateMessages) {}
}
