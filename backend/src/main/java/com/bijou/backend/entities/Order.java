package com.bijou.backend.entities;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name="orders")
@Builder
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class Order {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Version
    private Long version;
    @Column(updatable = false, nullable = false)
    private LocalDateTime createdAt;
    @Column(nullable = false)
    /** CAD, tax and shipping included. */
    private BigDecimal totalPrice;
    @Column(nullable = false)
    private String addressLine1;
    @Column
    private String addressLine2;
    @Column(nullable = false)
    private String city;
    /** Province code, e.g. "QC" — see {@link Province}. */
    @Column(nullable = false)
    private String state;
    @Column(nullable = false)
    private String postalCode;
    private String trackingNumber;
    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private Status status;
    @ManyToOne
    @JoinColumn(name = "client_id", nullable = false)
    private Client client;
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL)
    private List<OrderItem> orderItems;
    private String stripePaymentIntentId;
    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private Country country;
    /** GST, or HST in participating provinces (CAD). */
    @Column
    private BigDecimal gstHstAmount;
    /** Quebec sales tax (CAD); zero outside Quebec. */
    @Column
    private BigDecimal qstAmount;
    @Column
    private BigDecimal shippingFee;

    @PrePersist
    protected void onCreate(){
        this.createdAt = LocalDateTime.now();
        this.status = Status.AWAITING_PAYMENT;
    }
}
