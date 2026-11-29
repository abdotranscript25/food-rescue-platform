package com.foodrescue.deliveryservice.config;

import org.springframework.amqp.core.*;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class RabbitMQConfig {

    // Files pour les livraisons
    public static final String QUEUE_NAME = "delivery.queue";
    public static final String EXCHANGE_NAME = "delivery.exchange";
    public static final String ROUTING_KEY = "delivery.routingKey";

    // Files pour la synchronisation des livreurs
    public static final String DRIVER_QUEUE = "driver.sync.queue";
    public static final String DRIVER_EXCHANGE = "driver.exchange";
    public static final String DRIVER_ROUTING_KEY = "driver.sync";

    @Bean
    public Queue deliveryQueue() {
        return new Queue(QUEUE_NAME, true);
    }

    @Bean
    public TopicExchange deliveryExchange() {
        return new TopicExchange(EXCHANGE_NAME);
    }

    @Bean
    public Binding deliveryBinding(Queue deliveryQueue, TopicExchange deliveryExchange) {
        return BindingBuilder.bind(deliveryQueue).to(deliveryExchange).with(ROUTING_KEY);
    }

    // Configuration pour les livreurs
    @Bean
    public Queue driverQueue() {
        return new Queue(DRIVER_QUEUE, true);
    }

    @Bean
    public TopicExchange driverExchange() {
        return new TopicExchange(DRIVER_EXCHANGE);
    }

    @Bean
    public Binding driverBinding(Queue driverQueue, TopicExchange driverExchange) {
        return BindingBuilder.bind(driverQueue).to(driverExchange).with(DRIVER_ROUTING_KEY);
    }

    @Bean
    public MessageConverter jsonMessageConverter() {
        return new Jackson2JsonMessageConverter();
    }
}