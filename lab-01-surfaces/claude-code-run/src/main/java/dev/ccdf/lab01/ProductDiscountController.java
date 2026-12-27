package dev.ccdf.lab01;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.util.Currency;
import java.util.Map;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/products")
public class ProductDiscountController {

    private final ProductDiscountService productDiscountService;

    public ProductDiscountController(ProductDiscountService productDiscountService) {
        this.productDiscountService = productDiscountService;
    }

    @GetMapping("/total")
    public Map<Currency, BigDecimal> totalValue() {
        return productDiscountService.totalValueByCurrency();
    }

    /** Example: POST /products/discount?percentage=10 */
    @PostMapping("/discount")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void applyDiscountToAll(
            @RequestParam @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal percentage) {
        productDiscountService.applyDiscountToAll(percentage);
    }
}
