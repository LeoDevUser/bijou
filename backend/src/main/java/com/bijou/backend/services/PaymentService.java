package com.bijou.backend.services;

import java.math.BigDecimal;
import java.util.List;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.bijou.backend.entities.Client;
import com.bijou.backend.exception.AppException;
import com.bijou.backend.entities.Order;
import com.bijou.backend.entities.Status;
import com.bijou.backend.repositories.ClientRepository;
import com.bijou.backend.repositories.OrderRepository;
import com.stripe.exception.SignatureVerificationException;
import com.stripe.exception.StripeException;
import com.stripe.model.Customer;
import com.stripe.model.Event;
import com.stripe.model.PaymentIntent;
import com.stripe.model.StripeObject;
import com.stripe.net.Webhook;
import com.stripe.param.CustomerCreateParams;
import com.stripe.param.PaymentIntentCreateParams;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class PaymentService {

    private final OrderRepository orderRepository;
    private final ClientRepository clientRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final StripeModeService stripeModeService;

    /**
     * JVM-level lock that serialises Stripe customer creation per-process.
     * Prevents two concurrent first-orders from the same client both reaching
     * Customer.create() before either has saved the resulting stripeCustomerId.
     */
    private final java.util.concurrent.locks.ReentrantLock customerCreationLock =
            new java.util.concurrent.locks.ReentrantLock();

    public String createPaymentIntent(Client client, Order order) {
        try {
            String customerId = resolveCustomer(client);
            long amountCents = order.getTotalPrice().movePointRight(2).longValueExact();

            // Card only — the Payment Element also offers Apple Pay / Google Pay through
            // the card method when the browser supports them.
            PaymentIntentCreateParams.Builder paramsBuilder = PaymentIntentCreateParams.builder()
                .setAmount(amountCents)
                .setCurrency("cad")
                .setCustomer(customerId)
                .addPaymentMethodType("card")
                .putMetadata("orderId", order.getId().toString())
                .putMetadata("store", "vesabijoux");

            PaymentIntent intent = PaymentIntent.create(paramsBuilder.build());
            order.setStripePaymentIntentId(intent.getId());
            orderRepository.save(order);

            log.info("created payment intent {} for order {}", intent.getId(), order.getId());
            return intent.getClientSecret();

        } catch (StripeException e) {
            log.error("stripe error creating payment intent for order {}: {}", order.getId(), e.getMessage());
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "PAYMENT_INIT_FAILED");
        }
    }

    private String resolveCustomer(Client client) throws StripeException {
        // Fast path — already has a customer ID.
        if (client.getStripeCustomerId() != null) return client.getStripeCustomerId();

        // Slow path: acquire a JVM lock to prevent two concurrent first-orders from
        // creating duplicate Stripe customers for the same client.
        customerCreationLock.lock();
        try {
            // Re-read from DB now that we hold the lock — another thread may have
            // just created and saved the customer while we were waiting.
            Client fresh = clientRepository.findById(client.getId()).orElseThrow();
            if (fresh.getStripeCustomerId() != null) return fresh.getStripeCustomerId();

            CustomerCreateParams params = CustomerCreateParams.builder()
                .setEmail(fresh.getEmail())
                .setName(fresh.getFirstName() + " " + fresh.getLastName())
                .putMetadata("clientId", fresh.getId().toString())
                .build();

            Customer customer = Customer.create(params);
            fresh.setStripeCustomerId(customer.getId());
            clientRepository.save(fresh);
            log.info("created stripe customer {} for client {}", customer.getId(), fresh.getId());
            return customer.getId();
        } finally {
            customerCreationLock.unlock();
        }
    }

    @Transactional
    public void handleWebhook(String payload, String sigHeader) {
        Event event = null;
        // Verify against the active mode's secret first, then the other, so an event
        // that arrives around a test/live switch still validates.
        for (String secret : stripeModeService.webhookSecrets()) {
            try {
                event = Webhook.constructEvent(payload, sigHeader, secret);
                break;
            } catch (SignatureVerificationException e) {
                // try the next configured secret
            }
        }
        if (event == null) {
            log.warn("invalid stripe webhook signature");
            throw new AppException(HttpStatus.BAD_REQUEST, "WEBHOOK_SIGNATURE_INVALID");
        }

        StripeObject stripeObject;
        try {
            stripeObject = event.getDataObjectDeserializer().deserializeUnsafe();
        } catch (Exception e) {
            log.error("could not deserialize stripe event: {}", e.getMessage());
            throw new AppException(HttpStatus.BAD_REQUEST, "WEBHOOK_DESERIALIZE_FAILED");
        }

        if (!(stripeObject instanceof PaymentIntent intent)) return;

        switch (event.getType()) {
            case "payment_intent.succeeded"       -> handleSuccess(intent);
            case "payment_intent.payment_failed"  -> handleFailure(intent);
            case "payment_intent.created"         -> log.info("payment intent created");
            default -> log.info("unhandled stripe event type: {}", event.getType());
        }
    }

    public String getClientSecret(Client client, Long orderId) {
        Order order = orderRepository.findById(orderId).orElseThrow(() ->
            new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND"));
        if (!order.getClient().getId().equals(client.getId()))
            throw new AppException(HttpStatus.FORBIDDEN, "ORDER_ACCESS_DENIED");
        if (order.getStatus() != Status.AWAITING_PAYMENT)
            throw new AppException(HttpStatus.UNPROCESSABLE_CONTENT, "ORDER_NOT_AWAITING_PAYMENT");
        try {
            return PaymentIntent.retrieve(order.getStripePaymentIntentId()).getClientSecret();
        } catch (StripeException e) {
            log.error("failed to retrieve payment intent for order {}: {}", orderId, e.getMessage());
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "PAYMENT_RETRIEVE_FAILED");
        }
    }

    public void cancelIntent(String intentId) {
        try {
            PaymentIntent.retrieve(intentId).cancel();
        } catch (StripeException e) {
            log.warn("failed to cancel intent {}, check manually", intentId);
            throw new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "PAYMENT_CANCEL_FAILED");
        }
    }

    private void handleSuccess(PaymentIntent intent) {
        Order order = findOrderOrLog(intent.getId());
        if (order == null) return;
        if (order.getStatus() != Status.AWAITING_PAYMENT) return;

        log.info("payment succeeded for order #{} — amount: {} {} — intent: {}",
            order.getId(), intent.getAmount() / 100.0, intent.getCurrency().toUpperCase(), intent.getId());

        Client client = clientRepository.findById(order.getClient().getId())
            .orElseThrow(() -> new AppException(HttpStatus.INTERNAL_SERVER_ERROR, "CLIENT_NOT_FOUND"));

        eventPublisher.publishEvent(buildReceivedEvent(client, order));
        eventPublisher.publishEvent(buildConfirmationEvent(client, order));

        // Atomic SQL increment — avoids lost-update if two orders for the same client
        // succeed concurrently.
        clientRepository.incrementStats(client.getId(), order.getTotalPrice());
        eventPublisher.publishEvent(new PaymentSuccessEvent(client, order.getId()));
        log.info("updated stats for client {} after successful payment", client.getEmail());
    }

    private OrderReceivedEvent buildReceivedEvent(Client client, Order order) {
        return new OrderReceivedEvent(
            client.getEmail(),
            client.getFirstName(),
            client.getLanguage(),
            order.getId(),
            itemLines(client, order, OrderReceivedEvent.ItemLine::new),
            order.getTotalPrice(),
            nz(order.getGstHstAmount()),
            nz(order.getQstAmount()),
            nz(order.getShippingFee()),
            order.getAddressLine1(),
            order.getCity(),
            order.getState(),
            order.getPostalCode()
        );
    }

    private OrderConfirmationEvent buildConfirmationEvent(Client client, Order order) {
        return new OrderConfirmationEvent(
            client.getEmail(),
            client.getFirstName(),
            client.getLanguage(),
            order.getId(),
            itemLines(client, order, OrderConfirmationEvent.ItemLine::new),
            order.getTotalPrice(),
            nz(order.getGstHstAmount()),
            nz(order.getQstAmount()),
            nz(order.getShippingFee()),
            order.getAddressLine1(),
            order.getCity(),
            order.getState(),
            order.getPostalCode()
        );
    }

    @FunctionalInterface
    private interface LineFactory<T> {
        T create(String name, int quantity, BigDecimal unitPrice);
    }

    /** Order lines named in the client's language, falling back to any other. */
    private static <T> List<T> itemLines(Client client, Order order, LineFactory<T> factory) {
        return order.getOrderItems().stream()
            .map(oi -> {
                String en = oi.getItem().getNameEn();
                String fr = oi.getItem().getNameFr();
                String es = oi.getItem().getNameEs();
                String name = switch (client.getLanguage()) {
                    case FR -> fr != null ? fr : (en != null ? en : es);
                    case ES -> es != null ? es : (en != null ? en : fr);
                    default -> en != null ? en : (fr != null ? fr : es);
                };
                return factory.create(name, oi.getQuantity(), oi.getUnitPrice());
            }).toList();
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private void handleFailure(PaymentIntent intent) {
        Order order = findOrderOrLog(intent.getId());
        if (order == null) return;
        if (order.getStatus() != Status.AWAITING_PAYMENT) return;
        String reason = intent.getLastPaymentError() != null ? intent.getLastPaymentError().getMessage() : "unknown";
        log.warn("payment failed for order #{} — reason: {} — intent: {}", order.getId(), reason, intent.getId());
        eventPublisher.publishEvent(new PaymentFailedEvent(order.getClient(), order.getId()));
        try {
            intent.cancel();
        } catch (StripeException e) {
            log.warn("failed to cancel intent {}, check manually", intent.getId());
        }
    }

    private Order findOrderOrLog(String paymentIntentId) {
        return orderRepository.findByStripePaymentIntentId(paymentIntentId)
            .orElseGet(() -> {
                log.warn("no order found for payment intent {}", paymentIntentId);
                return null;
            });
    }
}
