package com.navan.travel.web;

import com.navan.travel.dto.CreateTransactionRequest;
import com.navan.travel.dto.PageResponse;
import com.navan.travel.dto.TransactionResponse;
import com.navan.travel.dto.UpdateTransactionRequest;
import com.navan.travel.service.TransactionService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.net.URI;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/transactions")
class TransactionController {

    private final TransactionService service;

    TransactionController(TransactionService service) {
        this.service = service;
    }

    @PostMapping
    ResponseEntity<TransactionResponse> create(@Valid @RequestBody CreateTransactionRequest request) {
        TransactionResponse created = service.create(request);
        return ResponseEntity.created(URI.create("/transactions/" + created.id())).body(created);
    }

    @GetMapping("/{id}")
    TransactionResponse get(@PathVariable String id) {
        return service.get(id);
    }

    @GetMapping
    PageResponse<TransactionResponse> list(@RequestParam(defaultValue = "50") @Min(1) @Max(100) int limit,
                                           @RequestParam(required = false) String cursor) {
        return service.list(limit, cursor);
    }

    @PatchMapping("/{id}")
    TransactionResponse update(@PathVariable String id, @Valid @RequestBody UpdateTransactionRequest request) {
        return service.update(id, request);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable String id) {
        service.delete(id);
    }
}
