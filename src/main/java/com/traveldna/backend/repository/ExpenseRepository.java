package com.traveldna.backend.repository;
import com.traveldna.backend.entity.TripExpense;
import com.traveldna.backend.model.ExpenseRow;
import com.traveldna.backend.model.ExpenseCategorySum;
import java.util.*;
import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
public interface ExpenseRepository extends JpaRepository<TripExpense, UUID> {
    @Query("select e.id, e.name, e.amount, e.category from TripExpense e where e.tripId = :tripId")
    Page<ExpenseRow> findItems(@Param("tripId") UUID tripId, Pageable pageable);
    @Query("select e.category, sum(e.amount), count(e) from TripExpense e where e.tripId = :tripId group by e.category order by e.category")
    List<ExpenseCategorySum> totals(@Param("tripId") UUID tripId);
    Optional<TripExpense> findByIdAndTripId(UUID id, UUID tripId);
    boolean existsByTripId(UUID tripId);
}
