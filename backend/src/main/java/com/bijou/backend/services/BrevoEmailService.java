package com.bijou.backend.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToIntFunction;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;
import org.springframework.core.ParameterizedTypeReference;
import org.thymeleaf.TemplateEngine;
import org.thymeleaf.context.Context;

import com.bijou.backend.auth.RegisterEvent;
import com.bijou.backend.entities.Province;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Component
@RequiredArgsConstructor
@Slf4j
public class BrevoEmailService {

    private static final String BREVO_API_URL = "https://api.brevo.com/v3/smtp/email";

    private final RestTemplate restTemplate;
    private final TemplateEngine templateEngine;
    private final MessageSource messageSource;
    private final AppSettingsService appSettingsService;
    private final JavaMailSender javaMailSender;

    @Value("${brevo.api.key}")
    private String apiKey;

    @Value("${spring.mail.sender}")
    private String senderEmail;

    // ── Core send ─────────────────────────────────────────────────────────────

    private void send(String to, String subject, String htmlContent) {
        if (appSettingsService.isRelayEnabled()) {
            sendViaBrevo(to, subject, htmlContent);
        } else {
            sendViaSmtp(to, subject, htmlContent);
        }
    }

    private void sendViaBrevo(String to, String subject, String htmlContent) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("api-key", apiKey);
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));

        Map<String, Object> body = Map.of(
            "sender", Map.of("email", senderEmail),
            "to", List.of(Map.of("email", to)),
            "subject", subject,
            "htmlContent", htmlContent
        );

        try {
            restTemplate.exchange(BREVO_API_URL, HttpMethod.POST, new HttpEntity<>(body, headers), Map.class);
            log.info("email sent to {} via Brevo", to);
        } catch (HttpClientErrorException e) {
            if (e.getStatusCode().value() == 429) {
                appSettingsService.autoDisable("RATE_LIMIT_EXCEEDED");
            } else {
                log.error("Brevo API error sending to {} — HTTP {}: {}", to, e.getStatusCode().value(), e.getResponseBodyAsString());
            }
        } catch (Exception e) {
            log.error("unexpected error sending email to {}: {}", to, e.getMessage(), e);
        }
    }

    @SuppressWarnings("unchecked")
    public BrevoQuotaView fetchDailyQuota() {
        String today = LocalDate.now().toString();
        String url = "https://api.brevo.com/v3/smtp/statistics/reports?startDate=" + today + "&endDate=" + today;

        HttpHeaders headers = new HttpHeaders();
        headers.set("api-key", apiKey);
        headers.setAccept(List.of(MediaType.APPLICATION_JSON));

        try {
            ResponseEntity<Map<String, Object>> response = restTemplate.exchange(url, HttpMethod.GET,
                    new HttpEntity<>(headers), new ParameterizedTypeReference<Map<String, Object>>() {});
            List<Map<String, Object>> reports = (List<Map<String, Object>>) response.getBody().get("reports");
            int sentToday = 0;
            if (reports != null && !reports.isEmpty()) {
                sentToday = ((Number) reports.get(0).getOrDefault("requests", 0)).intValue();
            }
            return new BrevoQuotaView(sentToday, Math.max(0, 300 - sentToday), 300);
        } catch (Exception e) {
            log.error("failed to fetch Brevo daily quota: {}", e.getMessage());
            return null;
        }
    }

    private void sendViaSmtp(String to, String subject, String htmlContent) {
        try {
            javaMailSender.send(message -> {
                MimeMessageHelper helper = new MimeMessageHelper(message, false, "UTF-8");
                helper.setFrom(senderEmail);
                helper.setTo(to);
                helper.setSubject(subject);
                helper.setText(htmlContent, true);
            });
            log.info("email sent to {} via direct SMTP (relay disabled — may land in spam)", to);
        } catch (Exception e) {
            log.error("direct SMTP send failed for {}: {}", to, e.getMessage(), e);
        }
    }

    // ── Event handlers ────────────────────────────────────────────────────────

    @Async("emailTaskExecutor")
    @EventListener
    public void handleOrderConfirmation(OrderConfirmationEvent event) {
        Locale locale = Locale.forLanguageTag(event.language().name().toLowerCase());
        Context ctx = orderContext(locale, event.firstName(), event.orderId(), event.items(),
            OrderConfirmationEvent.ItemLine::unitPrice, OrderConfirmationEvent.ItemLine::quantity,
            event.total(), event.gstHstAmount(), event.qstAmount(), event.shippingFee(),
            event.addressLine1(), event.city(), event.province(), event.postalCode());

        log.info("sending payment-confirmed email for order #{} to {}", event.orderId(), event.email());
        String subject = messageSource.getMessage("mail.order.subject", new Object[]{ event.orderId() }, locale);
        send(event.email(), subject, templateEngine.process("emails/order-confirmation", ctx));
    }

    @Async("emailTaskExecutor")
    @EventListener
    public void handleOrderReceived(OrderReceivedEvent event) {
        Locale locale = Locale.forLanguageTag(event.language().name().toLowerCase());
        Context ctx = orderContext(locale, event.firstName(), event.orderId(), event.items(),
            OrderReceivedEvent.ItemLine::unitPrice, OrderReceivedEvent.ItemLine::quantity,
            event.total(), event.gstHstAmount(), event.qstAmount(), event.shippingFee(),
            event.addressLine1(), event.city(), event.province(), event.postalCode());

        String subject = messageSource.getMessage("mail.received.subject", new Object[]{ event.orderId() }, locale);
        send(event.email(), subject, templateEngine.process("emails/order-received", ctx));
        log.info("sent order-received email for order #{} to {}", event.orderId(), event.email());
    }

    /** Shared variables of the order emails. All amounts in CAD. */
    private <T> Context orderContext(Locale locale, String firstName, Long orderId, List<T> items,
                                     Function<T, BigDecimal> unitPrice, ToIntFunction<T> quantity,
                                     BigDecimal total, BigDecimal gstHst, BigDecimal qst, BigDecimal shipping,
                                     String address, String city, String provinceCode, String postalCode) {
        Context ctx = new Context(locale);
        ctx.setVariable("firstName", firstName);
        ctx.setVariable("orderId", orderId);
        ctx.setVariable("items", items);
        ctx.setVariable("total", total);
        ctx.setVariable("address", address);
        ctx.setVariable("city", city);
        ctx.setVariable("postalCode", postalCode);
        Province province = Province.fromCode(provinceCode).orElse(null);
        ctx.setVariable("province", province != null ? province.name() : provinceCode);

        BigDecimal itemsSubtotal = items.stream()
            .map(i -> unitPrice.apply(i).multiply(BigDecimal.valueOf(quantity.applyAsInt(i))))
            .reduce(BigDecimal.ZERO, BigDecimal::add)
            .setScale(2, RoundingMode.HALF_UP);
        ctx.setVariable("itemsSubtotal", itemsSubtotal);
        ctx.setVariable("shippingFee", shipping);
        ctx.setVariable("hasShippingFee", shipping.signum() > 0);
        ctx.setVariable("gstHstAmount", gstHst);
        ctx.setVariable("hasGstHst", gstHst.signum() > 0);
        ctx.setVariable("isHst", province != null && province.isHst());
        ctx.setVariable("gstHstRate", percent(province != null ? province.getGstHstRate() : BigDecimal.ZERO));
        ctx.setVariable("qstAmount", qst);
        ctx.setVariable("hasQst", qst.signum() > 0);
        ctx.setVariable("qstRate", percent(TaxService.QST_RATE));
        ctx.setVariable("hasTaxBreakdown", shipping.add(gstHst).add(qst).signum() > 0);
        return ctx;
    }

    /** 0.09975 -> "9.975", 0.05 -> "5". */
    private static String percent(BigDecimal rate) {
        return rate.movePointRight(2).stripTrailingZeros().toPlainString();
    }

    @Async("emailTaskExecutor")
    @EventListener
    public void handleOrderShipped(OrderShippedEvent event) {
        Locale locale = Locale.forLanguageTag(event.language().name().toLowerCase());
        Context ctx = new Context(locale);
        ctx.setVariable("firstName", event.firstName());
        ctx.setVariable("orderId", event.orderId());
        ctx.setVariable("items", event.items());
        ctx.setVariable("trackingNumber", event.trackingNumber());
        ctx.setVariable("hasTracking", event.trackingNumber() != null);

        String subject = messageSource.getMessage("mail.shipped.subject", new Object[]{ event.orderId() }, locale);
        send(event.email(), subject, templateEngine.process("emails/order-shipped", ctx));
        log.info("sent order-shipped email for order #{} to {}", event.orderId(), event.email());
    }

    @Async("emailTaskExecutor")
    @EventListener
    public void handlePasswordChanged(PasswordChangedEvent event) {
        Locale locale = Locale.forLanguageTag(event.language().name().toLowerCase());
        Context ctx = new Context(locale);
        ctx.setVariable("firstName", event.firstName());
        ctx.setVariable("email", event.email());
        ctx.setVariable("contactEmail", appSettingsService.contactEmail());

        String subject = messageSource.getMessage("mail.password.subject", null, locale);
        send(event.email(), subject, templateEngine.process("emails/password-changed", ctx));
        log.info("sent password-changed email to {}", event.email());
    }

    @Async("emailTaskExecutor")
    @EventListener
    public void handleRegistration(RegisterEvent event) {
        Locale locale = Locale.forLanguageTag(event.language().name().toLowerCase());
        Context ctx = new Context(locale);
        ctx.setVariable("fullName", event.firstName() + " " + event.lastName());

        String subject = messageSource.getMessage("mail.welcome.subject", null, locale);
        send(event.email(), subject, templateEngine.process("emails/welcome", ctx));
        log.info("sent {} registration email to {}", event.language(), event.email());
    }
}
