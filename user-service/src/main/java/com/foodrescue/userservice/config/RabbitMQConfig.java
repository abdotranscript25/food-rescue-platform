package com.foodrescue.userservice.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    public static final String EXCHANGE_NAME = "driver.exchange";
    public static final String QUEUE_NAME = "driver.sync.queue";
    public static final String ROUTING_KEY = "driver.sync";

    @Bean
    public Queue driverQueue() {
        return new Queue(QUEUE_NAME, true);
    }

    @Bean
    public TopicExchange driverExchange() {
        return new TopicExchange(EXCHANGE_NAME);
    }

    @Bean
    public Binding driverBinding(Queue driverQueue, TopicExchange driverExchange) {
        return BindingBuilder.bind(driverQueue).to(driverExchange).with(ROUTING_KEY);
    }

    // ⬇️ AJOUT : Convertisseur JSON pour envoyer les messages proprement
    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}