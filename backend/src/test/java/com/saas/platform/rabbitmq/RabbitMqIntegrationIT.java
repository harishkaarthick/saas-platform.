package com.saas.platform.rabbitmq;

import com.saas.platform.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

class RabbitMqIntegrationIT extends AbstractIntegrationTest {
    @Autowired RabbitTemplate rabbitTemplate;

    @Test
    void publishesAndConsumesMessageAgainstRealRabbitMq() {
        String queueName = "integration.billing.events";
        rabbitAdmin.declareQueue(new Queue(queueName, false, false, true));

        rabbitTemplate.convertAndSend(queueName, "invoice-paid");

        Object received = rabbitTemplate.receiveAndConvert(queueName, 5000);
        assertThat(received).isEqualTo("invoice-paid");
    }

    @Test
    void confirmsOutboxEventOnConfiguredApplicationExchange() throws Exception {
        String payload = "{\"orderId\":\"confirm-101\"}";
        CorrelationData correlation = new CorrelationData("outbox-confirm-101");

        rabbitTemplate.convertAndSend("saas.events", "order.ordercreated", payload, correlation);

        CorrelationData.Confirm confirm = correlation.getFuture().get(5, TimeUnit.SECONDS);
        assertThat(confirm.ack()).isTrue();
        await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
            Object received = rabbitTemplate.receiveAndConvert("saas.events");
            assertThat(received).isEqualTo(payload);
        });
        assertThat(correlation.getReturned()).isNull();
    }
}
