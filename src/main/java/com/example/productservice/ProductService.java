package com.example.productservice;

import java.util.List;

import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class ProductService {
    private final ProductRepository repository;
    private final ApplicationEventPublisher events;

    public ProductService(ProductRepository repository, ApplicationEventPublisher events) {
        this.repository = repository;
        this.events = events;
    }

    @Cacheable("products")
    public List<Product> findAll() {
        return repository.findAll();
    }

    @Cacheable(value = "productById", key = "#id")
    public Product findById(long id) {
        return repository.findById(id).orElseThrow(() -> new ProductNotFoundException(id));
    }

    @Transactional
    @CacheEvict(cacheNames = {"products", "productById"}, allEntries = true)
    public Product create(Product product) {
        product.setId(null);
        return repository.save(product);
    }

    @Transactional
    @CacheEvict(cacheNames = {"products", "productById"}, allEntries = true)
    public Product update(long id, Product changes) {
        Product product = repository.findById(id).orElseThrow(() -> new ProductNotFoundException(id));
        product.setName(changes.getName());
        product.setPrice(changes.getPrice());
        Product saved = repository.save(product);
        events.publishEvent(ProductUpdated.from(saved));
        return saved;
    }

    @Transactional
    @CacheEvict(cacheNames = {"products", "productById"}, allEntries = true)
    public void delete(long id) {
        if (!repository.existsById(id)) {
            throw new ProductNotFoundException(id);
        }
        repository.deleteById(id);
    }
}
