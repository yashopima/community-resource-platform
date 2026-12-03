package com.crp.inventory.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.core.Binding;
import org.springframework.amqp.core.BindingBuilder;
import org.springframework.amqp.core.DirectExchange;
import org.springframework.amqp.core.Queue;
import org.springframework.amqp.core.QueueBuilder;
import org.springframework.amqp.core.TopicExchange;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.amqp.support.converter.Jackson2JsonMessageConverter;
import org.springframework.amqp.support.converter.MessageConverter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * RabbitMQ topology for reservation events.
 *
 *   Inventory Service --publishes--> [crp.reservation.exchange (topic)]
 *                                          |  routing key "reservation.*"
 *                                          v
 *                              [notification.reservation.queue] --consumed by--> Notification Service
 *                                          |  rejected / failed too often
 *                                          v
 *                       [crp.reservation.dlx] -> [notification.reservation.dlq]   (dead-letter queue)
 *
 * The SAME topology is declared in notification-service (declaring is idempotent as long as the
 * definitions are identical). Both sides declare it so that messages are never lost simply because
 * one service started before the other. The names below are the shared "contract" - keep both copies in sync.
 */
@Configuration
public class RabbitConfig {

    private static final Logger log = LoggerFactory.getLogger(RabbitConfig.class);

    public static final String EXCHANGE = "crp.reservation.exchange";
    public static final String DEAD_LETTER_EXCHANGE = "crp.reservation.dlx";

    public static final String QUEUE = "notification.reservation.queue";
    public static final String DEAD_LETTER_QUEUE = "notification.reservation.dlq";

    public static final String ROUTING_KEY_CREATED = "reservation.created";
    public static final String ROUTING_KEY_CONFIRMED = "reservation.confirmed";
    public static final String ROUTING_KEY_CANCELLED = "reservation.cancelled";

    /** The queue is bound with a wildcard so it receives created, confirmed and cancelled events. */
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

    /** Serialises events as JSON so they are readable in the RabbitMQ management UI. */
    @Bean
    public MessageConverter jsonMessageConverter(ObjectMapper objectMapper) {
        return new Jackson2JsonMessageConverter(objectMapper);
    }

    /**
     * RabbitTemplate with "publisher confirms" and "returns" callbacks:
     *  - confirm callback: the broker tells us whether it accepted (ack) or refused (nack) the message;
     *  - returns callback: the broker tells us the message could not be routed to any queue.
     * Here we only log both outcomes. A production system would retry or alert.
     * (These need spring.rabbitmq.publisher-confirm-type=correlated and publisher-returns=true.)
     */
    @Bean
    public RabbitTemplate rabbitTemplate(ConnectionFactory connectionFactory, MessageConverter jsonMessageConverter) {
        RabbitTemplate template = new RabbitTemplate(connectionFactory);
        template.setMessageConverter(jsonMessageConverter);
        template.setMandatory(true);
        template.setConfirmCallback((correlation, ack, cause) -> {
            String eventId = correlation != null ? correlation.getId() : "unknown";
            if (ack) {
                log.debug("Broker confirmed event {}", eventId);
            } else {
                log.error("Broker REJECTED (nack) event {}: {}", eventId, cause);
            }
        });
        template.setReturnsCallback(returned -> log.error(
                "Event could not be routed to any queue: exchange={}, routingKey={}, reply={}",
                returned.getExchange(), returned.getRoutingKey(), returned.getReplyText()));
        return template;
    }
}
