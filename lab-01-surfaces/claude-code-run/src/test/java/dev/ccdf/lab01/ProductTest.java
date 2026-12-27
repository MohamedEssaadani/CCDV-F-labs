package dev.ccdf.lab01;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.math.BigDecimal;
import java.util.Currency;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

class ProductTest {

    private static final Currency EUR = Currency.getInstance("EUR");

    @ParameterizedTest
    @CsvSource({
        "100.00, 10, 90.00",
        "19.99, 0, 19.99",
        "19.99, 100, 0.00",
        "0.05, 50, 0.03"
    })
    void appliesPercentageDiscount(BigDecimal price, BigDecimal percentage, BigDecimal expected) {
        Product product = new Product("Book", price, EUR);

        product.applyDiscount(percentage);

        assertEquals(expected, product.getPrice());
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "100.01"})
    void rejectsPercentageOutOfRange(BigDecimal percentage) {
        Product product = new Product("Book", new BigDecimal("100.00"), EUR);

        assertThrows(IllegalArgumentException.class, () -> product.applyDiscount(percentage));
        assertEquals(new BigDecimal("100.00"), product.getPrice());
    }

    @Test
    void rejectsNullPercentage() {
        Product product = new Product("Book", new BigDecimal("100.00"), EUR);

        assertThrows(IllegalArgumentException.class, () -> product.applyDiscount(null));
    }
}
