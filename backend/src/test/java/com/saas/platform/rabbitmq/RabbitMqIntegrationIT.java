package com.saas.platform.rabbitmq;

import com.saas.platform.AbstractIntegrationTest;
import org.junit.jupiter.api.Test;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Autowired;

import static org.assertj.core.api.Assertions.assertThat;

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
}
