package com.saas.platform.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitAdmin;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.rabbit.config.SimpleRabbitListenerContainerFactory;
import org.springframework.boot.amqp.autoconfigure.SimpleRabbitListenerContainerFactoryConfigurer;
import org.springframework.amqp.support.converter.JacksonJsonMessageConverter;
import org.springframework.amqp.support.converter.SimpleMessageConverter;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

@Configuration
@ConditionalOnProperty(prefix = "app.messaging.rabbit", name = "enabled", havingValue = "true", matchIfMissing = true)
public class RabbitConfig {

    @Bean
    public JacksonJsonMessageConverter jacksonJsonMessageConverter(JsonMapper jsonMapper) {
        return new JacksonJsonMessageConverter(jsonMapper);
    }

    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory,
                                         JacksonJsonMessageConverter converter) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(converter);
        template.setMandatory(true);
        return template;
    }

    @Bean
    public SimpleRabbitListenerContainerFactory rabbitListenerContainerFactory(
            ConnectionFactory connectionFactory,
            SimpleRabbitListenerContainerFactoryConfigurer configurer,
            JacksonJsonMessageConverter converter) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        factory.setMessageConverter(converter);
        return factory;
    }

    @Bean
    public SimpleRabbitListenerContainerFactory aiDeadLetterListenerContainerFactory(
            ConnectionFactory connectionFactory,
            SimpleRabbitListenerContainerFactoryConfigurer configurer) {
        SimpleRabbitListenerContainerFactory factory = new SimpleRabbitListenerContainerFactory();
        configurer.configure(factory, connectionFactory);
        // DLQ messages retain the original job __TypeId__ header. Treat the body as
        // opaque bytes here so the DLQ handler can validate JSON itself.
        factory.setMessageConverter(new SimpleMessageConverter());
        return factory;
    }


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
    public TopicExchange aiJobsPersistenceDlx() {
        return new TopicExchange("ai.jobs.persistence.dlx");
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
        return QueueBuilder.durable("ai.jobs.dlq")
            .withArgument("x-dead-letter-exchange", "ai.jobs.persistence.dlx")
            .withArgument("x-dead-letter-routing-key", "ai.persistence.failed")
            .build();
    }

    /** Terminal durable parking queue for failures persisting the primary AI DLQ. */
    @Bean
    public Queue aiJobsPersistenceFailureQueue() {
        return QueueBuilder.durable("ai.jobs.persistence-failures").build();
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

    @Bean
    public Binding aiPersistenceFailureBinding() {
        return BindingBuilder.bind(aiJobsPersistenceFailureQueue())
            .to(aiJobsPersistenceDlx()).with("ai.persistence.failed");
    }

    @Bean
    public Queue saasEventsQueue() {
        return QueueBuilder.durable("saas.events").build();
    }

    @Bean
    public Binding saasEventsBinding(Queue saasEventsQueue, TopicExchange saasEventsExchange) {
        return BindingBuilder.bind(saasEventsQueue).to(saasEventsExchange).with("#");
    }
}
