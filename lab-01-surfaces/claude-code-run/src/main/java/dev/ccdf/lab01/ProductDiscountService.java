package dev.ccdf.lab01;

import java.math.BigDecimal;
import java.util.Currency;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductDiscountService {

    private final ProductRepository productRepository;

    public ProductDiscountService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    /** Sum of product prices for each currency; empty when there are no products. */
    @Transactional(readOnly = true)
    public Map<Currency, BigDecimal> totalValueByCurrency() {
        return productRepository.findAll().stream()
                .collect(Collectors.toMap(Product::getCurrency, Product::getPrice, BigDecimal::add));
    }

    /** Reduces every product's price by the given percentage, from 0 to 100. */
    @Transactional
    public void applyDiscountToAll(BigDecimal percentage) {
        // Entities loaded in this transaction are saved on commit; no save() call is needed.
        productRepository.findAll().forEach(product -> product.applyDiscount(percentage));
    }
}
