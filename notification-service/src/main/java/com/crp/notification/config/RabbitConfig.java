package com.crp.notification.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.support.converter.DefaultJackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JavaTypeMapper;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ topology - an IDENTICAL copy of the one in inventory-service's RabbitConfig (the shared contract).
 * Both services declare it so that startup order does not matter. If you change a name or argument here,
 * change it there too, otherwise RabbitMQ rejects the second declaration (PRECONDITION_FAILED).
 *
 *   crp.reservation.exchange (topic) --"reservation.*"--> notification.reservation.queue
 *   rejected/failed messages -> crp.reservation.dlx --> notification.reservation.dlq
 */
@Configuration
public class RabbitConfig {

    public static final String EXCHANGE = "crp.reservation.exchange";
    public static final String DEAD_LETTER_EXCHANGE = "crp.reservation.dlx";
    public static final String QUEUE = "notification.reservation.queue";
    public static final String DEAD_LETTER_QUEUE = "notification.reservation.dlq";
    public static final String BINDING_PATTERN = "reservation.*";
    public static final String DEAD_LETTER_ROUTING_KEY = "notification.reservation.dead";

    @Bean
    public TopicExchange reservationExchange() {
        return new TopicExchange(EXCHANGE, true, false);
    }

    @Bean
    public DirectExchange deadLetterExchange() {
        return new DirectExchange(DEAD_LETTER_EXCHANGE, true, false);
    }

    @Bean
    public Queue reservationQueue() {
        return QueueBuilder.durable(QUEUE)
                .withArgument("x-dead-letter-exchange", DEAD_LETTER_EXCHANGE)
                .withArgument("x-dead-letter-routing-key", DEAD_LETTER_ROUTING_KEY)
                .build();
    }

    @Bean
    public Queue deadLetterQueue() {
        return QueueBuilder.durable(DEAD_LETTER_QUEUE).build();
    }

    @Bean
    public Binding reservationBinding(Queue reservationQueue, TopicExchange reservationExchange) {
        return BindingBuilder.bind(reservationQueue).to(reservationExchange).with(BINDING_PATTERN);
    }

    @Bean
    public Binding deadLetterBinding(Queue deadLetterQueue, DirectExchange deadLetterExchange) {
        return BindingBuilder.bind(deadLetterQueue).to(deadLetterExchange).with(DEAD_LETTER_ROUTING_KEY);
    }

    /**
     * JSON converter. The producer's messages carry a Java class name header that does not exist here
     * (different service, different package), so we tell the converter to IGNORE it and instead deserialize
     * into the parameter type of the @RabbitListener method (TypePrecedence.INFERRED).
     */
    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        Jackson2JsonMessageConverter converter = new Jackson2JsonMessageConverter(objectMapper);
        DefaultJackson2JavaTypeMapper typeMapper = new DefaultJackson2JavaTypeMapper();
        typeMapper.setTypePrecedence(Jackson2JavaTypeMapper.TypePrecedence.INFERRED);
        typeMapper.setTrustedPackages("com.crp.notification.dto");
        converter.setJavaTypeMapper(typeMapper);
        return converter;
    }
}
