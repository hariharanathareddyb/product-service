package com.example.productservice;

import java.math.BigDecimal;
import java.util.UUID;

record ProductUpdated(UUID eventId, String eventType, long productId, String name, BigDecimal price) {
    static ProductUpdated from(Product product) {
        return new ProductUpdated(UUID.randomUUID(), "ProductUpdated", product.getId(),
                product.getName(), product.getPrice());
    }
}
