package com.traveldna.backend.entity;
import com.traveldna.backend.model.ExpenseCategory;
import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import lombok.*;
@Entity
@Table(name="expenses", schema="traveldna")
@Getter
@NoArgsConstructor(access=AccessLevel.PROTECTED)
public class TripExpense {
    @Id @GeneratedValue(strategy=GenerationType.UUID) private UUID id;
    @Column(name="trip_id", nullable=false) private UUID tripId;
    @Column(nullable=false, length=120) private String name;
    @Column(nullable=false, precision=15, scale=3) private BigDecimal amount;
    @Enumerated(EnumType.STRING) @Column(nullable=false, length=24) private ExpenseCategory category;
    @Column(name="created_at", nullable=false, updatable=false) private Instant createdAt;
    public TripExpense(UUID tripId, String name, BigDecimal amount, ExpenseCategory category) {
        this.tripId=tripId; this.createdAt=Instant.now(); update(name,amount,category);
    }
    public void update(String name, BigDecimal amount, ExpenseCategory category) {
        this.name=name; this.amount=amount; this.category=category;
    }
}
