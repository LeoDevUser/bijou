package com.bijou.backend.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import com.bijou.backend.entities.Client;
import com.bijou.backend.exception.AppException;
import com.bijou.backend.entities.Country;
import com.bijou.backend.entities.Province;
import com.bijou.backend.entities.Item;
import com.bijou.backend.entities.ItemSize;
import com.bijou.backend.entities.Order;
import com.bijou.backend.entities.OrderItem;
import com.bijou.backend.entities.Role;
import com.bijou.backend.entities.Status;
import com.bijou.backend.entities.Store;
import com.bijou.backend.repositories.ClientRepository;
import com.bijou.backend.repositories.ItemRepository;
import com.bijou.backend.repositories.OrderRepository;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@Slf4j
@RequiredArgsConstructor
public class OrderService {
    private static final Map<Status, Set<Status>> VALID_TRANSITIONS = Map.of(
        Status.AWAITING_PAYMENT, Set.of(Status.PROCESSING),
        Status.PROCESSING,       Set.of(Status.SHIPPED, Status.CANCELLED),
        Status.SHIPPED,          Set.of(Status.DELIVERED, Status.CANCELLED),
        Status.DELIVERED,        Set.of(),
        Status.CANCELLED,        Set.of()
    );

    private final OrderRepository orderRepository;
    private final ItemRepository itemRepository;
    private final ClientRepository clientRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final TaxService taxService;
    private final ShippingService shippingService;

    @Transactional
    public Order create(Client client, OrderRequest req) {
        // Canada-only: validate the destination before touching stock.
        Province province = CanadianAddress.province(req.state());
        String postalCode = CanadianAddress.postalCode(req.postalCode());
        if (isBlank(req.addressLine1()) || isBlank(req.city())) {
            throw new AppException(HttpStatus.BAD_REQUEST, "ADDRESS_REQUIRED");
        }

        List<Long> itemIds = req.items().stream()
            .map(OrderItemRequest::itemId)
            .distinct()
            .toList();

        Map<Long, Item> itemMap = itemRepository.findAllByIdWithLock(itemIds)
            .stream()
            .collect(Collectors.toMap(Item::getId, item -> item));

        // then check all items were found
        if (itemMap.size() != itemIds.size()) {
            throw new AppException(HttpStatus.NOT_FOUND, "ITEMS_NOT_FOUND");
        }
        // Check stock and decrement in one pass (whole method is transactional, so any
        // later failure rolls the decrements back). Sized items draw from the chosen
        // size's stock and price; single-option items from the item's own.
        List<OrderItem> orderItems = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (OrderItemRequest orderItemReq : req.items()) {
            Item item = itemMap.get(orderItemReq.itemId());
            OrderItem.OrderItemBuilder builder = OrderItem.builder().item(item).quantity(orderItemReq.quantity());
            BigDecimal basePrice;
            if (!item.getSizes().isEmpty()) {
                ItemSize size = item.getSizes().stream()
                    .filter(s -> s.getId().equals(orderItemReq.sizeId()))
                    .findFirst()
                    .orElseThrow(() -> new AppException(HttpStatus.BAD_REQUEST, "SIZE_REQUIRED", item.getNameEn()));
                if (size.getStock() < orderItemReq.quantity()) {
                    log.warn("size {} of item {} has insufficient stock", size.label(), item.getNameEn());
                    throw new AppException(HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_STOCK", item.getNameEn());
                }
                size.setStock(size.getStock() - orderItemReq.quantity());
                basePrice = size.getPrice();
                builder.itemSize(size).sizeLabel(size.label());
            } else {
                if (item.getStock() < orderItemReq.quantity()) {
                    log.warn("item {} has insufficient stock", item.getNameEn());
                    throw new AppException(HttpStatus.UNPROCESSABLE_CONTENT, "INSUFFICIENT_STOCK", item.getNameEn());
                }
                item.setStock(item.getStock() - orderItemReq.quantity());
                basePrice = item.getPrice();
            }
            BigDecimal unitPrice = item.getDiscountPercent() != null && item.getDiscountPercent() > 0
                ? basePrice.multiply(BigDecimal.valueOf(100 - item.getDiscountPercent()).movePointLeft(2))
                : basePrice;
            OrderItem orderItem = builder.unitPrice(unitPrice).build();
            orderItems.add(orderItem);
            total = total.add(orderItem.getUnitPrice().multiply(BigDecimal.valueOf(orderItem.getQuantity())));
        }


        // Shipping first: it is part of the sales-tax base.
        BigDecimal subtotal    = total;
        BigDecimal shippingFee = shippingService.fee(province, subtotal);
        TaxResult taxResult    = taxService.calculate(province, subtotal, shippingFee);
        total = subtotal.add(shippingFee).add(taxResult.total()).setScale(2, RoundingMode.HALF_UP);
        log.info("fee breakdown — subtotal: {}, shipping: {}, gst/hst: {}, qst: {}",
            subtotal, shippingFee, taxResult.gstHstAmount(), taxResult.qstAmount());

        //update order and link OrderItems
        Order order = Order.builder()
            .addressLine1(req.addressLine1().trim())
            .addressLine2(req.addressLine2())
            .city(req.city().trim())
            .state(province.name())
            .postalCode(postalCode)
            .country(Country.CANADA)
            .orderItems(orderItems)
            .totalPrice(total)
            .gstHstAmount(taxResult.gstHstAmount())
            .qstAmount(taxResult.qstAmount())
            .shippingFee(shippingFee)
            .client(client)
            .build();
        order.getOrderItems().forEach(oi -> oi.setOrder(order));
        orderRepository.save(order);
        log.info("created order #{} for client {} (total: {})", order.getId(), client.getEmail(), total);

        return order;
    }

    @Transactional
    public String cancel(Client client, Long orderid) {
        Order order = orderRepository.findById(orderid).orElseThrow( () ->
                new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND")
                );
        if (!order.getClient().getId().equals(client.getId()) && client.getRole() != Role.ADMIN) {
            throw new AppException(HttpStatus.FORBIDDEN, "ORDER_ACCESS_DENIED");
        }

        if (order.getStatus() == Status.CANCELLED ||
            order.getStatus() == Status.SHIPPED ||
            order.getStatus() == Status.DELIVERED)
            throw new AppException(HttpStatus.UNPROCESSABLE_CONTENT, "ORDER_CANCEL_NOT_ALLOWED", order.getStatus().toString());

        //we can go ahead and cancel the order
        List<OrderItem> orderItems = order.getOrderItems();
        List<Long> itemIds = orderItems.stream()
            .map(orderItem -> orderItem.getItem().getId())
            .distinct()
            .toList();
        Map<Long, Item> itemMap = itemRepository.findAllByIdWithLock(itemIds).stream()
            .collect(Collectors.toMap(Item::getId, item -> item));

        orderItems.forEach(orderItem -> {
            Item item = itemMap.get(orderItem.getItem().getId());
            if (item == null) {
                log.warn("item {} no longer exists, skipping stock restoration", orderItem.getItem().getId());
                return;
            }
            if (orderItem.getItemSize() != null) {
                // Restore to the specific size; skip if the size was since deleted.
                Long sizeId = orderItem.getItemSize().getId();
                item.getSizes().stream()
                    .filter(s -> s.getId().equals(sizeId))
                    .findFirst()
                    .ifPresentOrElse(
                        s -> s.setStock(s.getStock() + orderItem.getQuantity()),
                        () -> log.warn("size {} no longer exists, skipping stock restoration", sizeId));
            } else {
                item.setStock(item.getStock() + orderItem.getQuantity());
            }
        });

        order.setStatus(Status.CANCELLED);
        orderRepository.save(order);
        log.info("cancelled order #{} for client {}", order.getId(), client.getEmail());
        return order.getStripePaymentIntentId();
    }

    @Transactional
    public void updateSales(Client client, Long orderid) {
        Order order = orderRepository.findById(orderid).orElseThrow( () ->
                new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND")
                );
        if (order.getStatus() == Status.CANCELLED ||
            order.getStatus() == Status.SHIPPED ||
            order.getStatus() == Status.DELIVERED)
            throw new AppException(HttpStatus.UNPROCESSABLE_CONTENT, "ORDER_CANCEL_NOT_ALLOWED", order.getStatus().toString());

        // Atomic SQL increments — avoids lost-update when two orders containing the
        // same item are confirmed concurrently. No pessimistic lock needed here because
        // each UPDATE operates atomically at the DB level.
        List<OrderItem> orderItems = order.getOrderItems();
        orderItems.forEach(orderItem -> {
            BigDecimal totalSold = orderItem.getUnitPrice().multiply(BigDecimal.valueOf(orderItem.getQuantity()));
            itemRepository.incrementSalesStats(
                    orderItem.getItem().getId(), orderItem.getQuantity(), totalSold);
        });

        order.setStatus(Status.PROCESSING);
        orderRepository.save(order);
        log.info("order {} moved to PROCESSING after successful payment", order.getId());
    }

    public TaxPreviewResponse taxPreview(TaxPreviewRequest req) {
        List<Long> itemIds = req.items().stream()
            .map(OrderItemRequest::itemId)
            .distinct()
            .toList();
        Map<Long, Item> itemMap = itemRepository.findAllById(itemIds)
            .stream()
            .collect(Collectors.toMap(Item::getId, item -> item));

        List<OrderItem> orderItems = new ArrayList<>();
        BigDecimal subtotal = BigDecimal.ZERO;
        for (OrderItemRequest r : req.items()) {
            Item item = itemMap.get(r.itemId());
            if (item == null) continue;
            BigDecimal basePrice = item.getPrice();
            if (r.sizeId() != null && !item.getSizes().isEmpty()) {
                basePrice = item.getSizes().stream()
                    .filter(s -> s.getId().equals(r.sizeId()))
                    .findFirst()
                    .map(ItemSize::getPrice)
                    .orElse(item.getPrice());
            }
            BigDecimal unitPrice = item.getDiscountPercent() != null && item.getDiscountPercent() > 0
                ? basePrice.multiply(BigDecimal.valueOf(100 - item.getDiscountPercent()).movePointLeft(2))
                : basePrice;
            OrderItem oi = OrderItem.builder().item(item).quantity(r.quantity()).unitPrice(unitPrice).build();
            orderItems.add(oi);
            subtotal = subtotal.add(unitPrice.multiply(BigDecimal.valueOf(r.quantity())));
        }

        // Province may not be chosen yet: quote the standard shipping zone and no tax.
        Province province = Province.fromCode(req.state()).orElse(null);
        BigDecimal shippingFee = shippingService.fee(province, subtotal);
        TaxResult taxResult = province != null
            ? taxService.calculate(province, subtotal, shippingFee)
            : new TaxResult(BigDecimal.ZERO.setScale(2), BigDecimal.ZERO.setScale(2));
        return new TaxPreviewResponse(
            subtotal.setScale(2, RoundingMode.HALF_UP),
            shippingFee,
            taxResult.gstHstAmount(),
            taxResult.qstAmount(),
            subtotal.add(shippingFee).add(taxResult.total()).setScale(2, RoundingMode.HALF_UP)
        );
    }

    private static boolean isBlank(String s) {
        return s == null || s.isBlank();
    }

    /** Customer-facing view — carries no store information. */
    public OrderView toOrderView(Order order) {
        return toOrderView(order, false);
    }

    /** Admin view — adds each item's store and the order's per-store split. */
    public OrderView toAdminOrderView(Order order) {
        return toOrderView(order, true);
    }

    private OrderView toOrderView(Order order, boolean admin) {
        Client client = order.getClient();
        return new OrderView(
                order.getAddressLine1(),
                order.getAddressLine2(),
                order.getCity(),
                order.getState(),
                order.getPostalCode(),
                client.getEmail(),
                client.getFirstName(),
                client.getLastName(),
                order.getOrderItems().stream()
                .map(orderItem -> {
                    var item = orderItem.getItem();
                    return new OrderItemView(
                        item.getId(),
                        orderItem.getSizeLabel(),
                        orderItem.getUnitPrice(),
                        orderItem.getQuantity(),
                        item.getNameEn(),
                        item.getNameFr(),
                        item.getNameEs(),
                        item.getAssets().isEmpty() ? null : item.getAssets().get(0).getImageUrl(),
                        item.getAssets().isEmpty() ? "image" : item.getAssets().get(0).getResourceType(),
                        item.isActive(),
                        admin ? item.getStore() : null
                    );
                }).toList(),
                order.getTrackingNumber(),
                order.getTotalPrice(),
                order.getCreatedAt(),
                order.getStatus(),
                order.getId(),
                order.getCountry(),
                order.getGstHstAmount(),
                order.getQstAmount(),
                order.getShippingFee(),
                admin ? storeShares(order) : null);
    }

    /**
     * Splits an order between the stores whose items it contains, pro rata to each
     * store's item subtotal. Shipping is pooled as a fee, GST/HST and QST as tax. The
     * last store takes the rounding remainder so the parts add up to the order's
     * amounts exactly.
     */
    private List<StoreShareView> storeShares(Order order) {
        Map<Store, BigDecimal> subtotals = new EnumMap<>(Store.class);
        for (OrderItem oi : order.getOrderItems()) {
            BigDecimal line = oi.getUnitPrice().multiply(BigDecimal.valueOf(oi.getQuantity()));
            subtotals.merge(oi.getItem().getStore(), line, BigDecimal::add);
        }
        BigDecimal total = subtotals.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal fees = nz(order.getShippingFee());
        BigDecimal tax = nz(order.getGstHstAmount()).add(nz(order.getQstAmount()));

        List<StoreShareView> shares = new ArrayList<>();
        BigDecimal feesLeft = fees;
        BigDecimal taxLeft = tax;
        int i = 0;
        for (Map.Entry<Store, BigDecimal> e : subtotals.entrySet()) {
            boolean last = ++i == subtotals.size();
            BigDecimal ratio = total.signum() == 0
                ? BigDecimal.ONE.divide(BigDecimal.valueOf(subtotals.size()), 4, RoundingMode.HALF_UP)
                : e.getValue().divide(total, 4, RoundingMode.HALF_UP);
            BigDecimal storeFees = last ? feesLeft : fees.multiply(ratio).setScale(2, RoundingMode.HALF_UP);
            BigDecimal storeTax = last ? taxLeft : tax.multiply(ratio).setScale(2, RoundingMode.HALF_UP);
            feesLeft = feesLeft.subtract(storeFees);
            taxLeft = taxLeft.subtract(storeTax);
            shares.add(new StoreShareView(e.getKey(), e.getValue(), ratio, storeFees, storeTax));
        }
        return shares;
    }

    private static BigDecimal nz(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    @Transactional
    public List<OrderView> getOrders(Client client) {
        List<Order> orders = orderRepository.findByClient(client);
        return orders.stream()
            .map(order -> toOrderView(order))
            .toList();
    }


    @Transactional
    public OrderView getOrder(Client client, Long id) {
        Order order = orderRepository.findById(id).orElseThrow( () ->
                new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND")
            );
        if (client.getRole() != Role.ADMIN) {
            throw new AppException(HttpStatus.FORBIDDEN, "ADMIN_ONLY");
        } 
        return toAdminOrderView(order);
    }

    @Transactional
    public List<OrderView> getAllOrders(Client client) {
        if (client.getRole() != Role.ADMIN) {
            throw new AppException(HttpStatus.FORBIDDEN, "ADMIN_ONLY");
        }
        return orderRepository.findAll()
            .stream()
            .map(order -> toAdminOrderView(order))
            .toList();
    }

    @Transactional
    public List<OrderView> getOrdersByStatus(Client client, Status status) {
        if (client.getRole() != Role.ADMIN) {
            throw new AppException(HttpStatus.FORBIDDEN, "ADMIN_ONLY");
        }
        return orderRepository.findByStatus(status)
            .stream()
            .map(order -> toAdminOrderView(order))
            .toList();
    }

    @Transactional
    public void changeStatus(Long id, Status status) {
        Order order = orderRepository.findById(id).orElseThrow( () ->
                new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND")
            );
        if (!VALID_TRANSITIONS.getOrDefault(order.getStatus(), Set.of()).contains(status)) {
            throw new AppException(HttpStatus.BAD_REQUEST, "INVALID_STATUS_TRANSITION");
        }
        if (status == Status.CANCELLED) {
            cancel(order.getClient(), id);
            return;
        }
        Status oldStatus = order.getStatus();
        order.setStatus(status);
        orderRepository.save(order);
        log.info("order {} changed status from {} to {}", order.getId(), oldStatus, order.getStatus());

        if (status == Status.SHIPPED) {
            Client client = order.getClient();
            List<OrderShippedEvent.ItemLine> lines = order.getOrderItems().stream()
                .map(oi -> {
                    String en = oi.getItem().getNameEn();
                    String fr = oi.getItem().getNameFr();
                    String es = oi.getItem().getNameEs();
                    String name = switch (client.getLanguage()) {
                        case FR -> fr != null ? fr : (en != null ? en : es);
                        case ES -> es != null ? es : (en != null ? en : fr);
                        default -> en != null ? en : (fr != null ? fr : es);
                    };
                    return new OrderShippedEvent.ItemLine(name, oi.getQuantity(), oi.getUnitPrice());
                }).toList();
            eventPublisher.publishEvent(new OrderShippedEvent(
                client.getEmail(),
                client.getFirstName(),
                client.getLanguage(),
                order.getId(),
                order.getTrackingNumber(),
                lines
            ));
        }
    }

    @Transactional
    public void setTracking(Long id, String tracking) {
        Order order = orderRepository.findById(id).orElseThrow( () ->
                new AppException(HttpStatus.NOT_FOUND, "ORDER_NOT_FOUND")
            );
        order.setTrackingNumber(tracking);
        orderRepository.save(order);
        log.info("set tracking number {} for order {}", order.getTrackingNumber(),order.getId());
    }
}
