package com.saas.platform.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitConfig {

    @Bean
    public RabbitAdmin rabbitAdmin(ConnectionFactory connectionFactory) {
        return new RabbitAdmin(connectionFactory);
    }

    @Bean
    public TopicExchange saasEventsExchange() {
        return new TopicExchange("saas.events");
    }

    @Bean
    public TopicExchange aiJobsExchange() {
        return new TopicExchange("ai.jobs");
    }

    @Bean
    public TopicExchange aiJobsDlx() {
        return new TopicExchange("ai.jobs.dlx");
    }

    @Bean
    public Queue aiJobsImageQueue() {
        return QueueBuilder.durable("ai.jobs.image")
            .withArgument("x-dead-letter-exchange", "ai.jobs.dlx")
            .withArgument("x-dead-letter-routing-key", "ai.failed")
            .build();
    }

    @Bean
    public Queue aiJobsTextQueue() {
        return QueueBuilder.durable("ai.jobs.text")
            .withArgument("x-dead-letter-exchange", "ai.jobs.dlx")
            .withArgument("x-dead-letter-routing-key", "ai.failed")
            .build();
    }

    @Bean
    public Queue aiJobsDlq() {
        return QueueBuilder.durable("ai.jobs.dlq").build();
    }

    @Bean
    public Binding aiImageBinding() {
        return BindingBuilder.bind(aiJobsImageQueue()).to(aiJobsExchange()).with("ai.image.*");
    }

    @Bean
    public Binding aiTextBinding() {
        return BindingBuilder.bind(aiJobsTextQueue()).to(aiJobsExchange()).with("ai.text.*");
    }

    @Bean
    public Binding aiDlxBinding() {
        return BindingBuilder.bind(aiJobsDlq()).to(aiJobsDlx()).with("ai.failed");
    }
}
