package com.example.securitylab;

import java.math.BigDecimal;
import java.util.concurrent.atomic.AtomicReference;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

@RestController
@RequestMapping("/api/products")
class ProductController {
    private final AtomicReference<Product> keyboard = new AtomicReference<>(
            new Product(1, "Practice Keyboard", new BigDecimal("52.00")));

    @GetMapping
    Flux<Product> list() {
        return Mono.fromSupplier(keyboard::get).flux();
    }

    @GetMapping("/{id}")
    Mono<Product> get(@PathVariable long id) {
        return Mono.fromSupplier(() -> {
            requireKeyboard(id);
            return keyboard.get();
        });
    }

    @PutMapping("/{id}")
    Mono<Product> update(@PathVariable long id, @RequestBody Mono<PriceChange> request) {
        return request.map(change -> {
            requireKeyboard(id);
            if (change.price() == null || change.price().signum() < 0 || change.price().stripTrailingZeros().scale() > 2) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a nonnegative price with up to two decimal places");
            }
            return keyboard.updateAndGet(product -> new Product(product.id(), product.name(), change.price()));
        });
    }

    private void requireKeyboard(long id) {
        if (id != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Product not found");
        }
    }

    record Product(long id, String name, BigDecimal price) {}
    record PriceChange(BigDecimal price) {}
}
