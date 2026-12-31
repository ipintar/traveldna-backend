package com.traveldna.backend.service;
import com.traveldna.backend.entity.TripExpense;
import com.traveldna.backend.model.*;
import com.traveldna.backend.repository.ExpenseRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.web.server.ResponseStatusException;
@Service
@RequiredArgsConstructor
@Transactional(readOnly=true)
public class ExpenseService {
    private final ExpenseRepository repository;
    private final TripAccess access;
    private final ApplicationEventPublisher events;
    @Transactional(readOnly=true, isolation=Isolation.REPEATABLE_READ)
    public ExpensePage list(UUID tripId, Pageable pageable) {
        var trip=access.requireReadable(tripId);
        if(pageable.getOffset()>Integer.MAX_VALUE) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Page offset is too large");
        int digits=digits(trip.getExpenseCurrency());
        var sums=repository.totals(tripId);
        var total=sums.stream().map(ExpenseCategorySum::amount).reduce(BigDecimal.ZERO,BigDecimal::add);
        var page=repository.findItems(tripId,PageRequest.of(pageable.getPageNumber(),pageable.getPageSize(),Sort.by(Sort.Direction.DESC,"createdAt","id")));
        return new ExpensePage(page.stream().map(e->new ExpenseResponse(e.id(),e.name(),money(e.amount(),digits),e.category())).toList(),
            page.getNumber(),page.getSize(),page.hasNext(),page.getTotalElements(),page.getTotalPages(),trip.getExpenseCurrency(),digits,money(total,digits),
            sums.stream().map(s->new ExpenseCategoryTotal(s.category(),money(s.amount(),digits))).toList());
    }
    @Transactional
    public void currency(UUID tripId, ExpenseCurrencyRequest request) {
        var trip=access.requireEditableForUpdate(tripId); digits(request.currency());
        if(trip.getExpenseCurrency().equals(request.currency())) return;
        if(repository.existsByTripId(tripId)) throw new ResponseStatusException(HttpStatus.CONFLICT,"Remove all expenses before changing currency. Amounts are not converted.");
        trip.changeExpenseCurrency(request.currency()); events.publishEvent(new TripChanged(tripId));
    }
    @Transactional
    public ExpenseResponse create(UUID tripId, ExpenseRequest request) {
        var trip=access.requireEditableForUpdate(tripId);
        int digits=digits(trip.getExpenseCurrency());
        requireCurrency(trip.getExpenseCurrency(),request.currency());
        var amount=validatedAmount(request.amount(),digits);
        var item=repository.save(new TripExpense(tripId,request.name(),amount,request.category()));
        events.publishEvent(new TripChanged(tripId)); return response(item,digits);
    }
    @Transactional
    public ExpenseResponse update(UUID tripId, UUID id, ExpenseRequest request) {
        var trip=access.requireEditableForUpdate(tripId); int digits=digits(trip.getExpenseCurrency());
        var item=requireItem(tripId,id); requireCurrency(trip.getExpenseCurrency(),request.currency());
        var amount=validatedAmount(request.amount(),digits);
        if(!item.getName().equals(request.name()) || item.getAmount().compareTo(amount)!=0 || item.getCategory()!=request.category()) {
            item.update(request.name(),amount,request.category()); events.publishEvent(new TripChanged(tripId));
        }
        return response(item,digits);
    }
    @Transactional
    public void delete(UUID tripId, UUID id) {
        access.requireEditableForUpdate(tripId); repository.delete(requireItem(tripId,id)); events.publishEvent(new TripChanged(tripId));
    }
    private TripExpense requireItem(UUID tripId, UUID id) {
        return repository.findByIdAndTripId(id,tripId).orElseThrow(()->new ResponseStatusException(HttpStatus.NOT_FOUND,"Expense not found"));
    }
    private ExpenseResponse response(TripExpense e,int digits) { return new ExpenseResponse(e.getId(),e.getName(),money(e.getAmount(),digits),e.getCategory()); }
    private String money(BigDecimal amount,int digits) { return amount.setScale(digits,RoundingMode.UNNECESSARY).toPlainString(); }
    private BigDecimal validatedAmount(BigDecimal amount,int digits) {
        try { return amount.setScale(digits,RoundingMode.UNNECESSARY); }
        catch(ArithmeticException invalid) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Too many decimal places for this currency"); }
    }
    private void requireCurrency(String actual,String expected) {
        if(!actual.equals(expected)) throw new ResponseStatusException(HttpStatus.CONFLICT,"Currency changed. Refresh expenses before saving.");
    }
    private int digits(String code) {
        try {
            int digits=Currency.getInstance(code).getDefaultFractionDigits();
            if(digits<0 || digits>3) throw new IllegalArgumentException();
            return digits;
        } catch(IllegalArgumentException invalid) { throw new ResponseStatusException(HttpStatus.BAD_REQUEST,"Use a supported ISO currency code such as EUR, USD or JPY"); }
    }
}
