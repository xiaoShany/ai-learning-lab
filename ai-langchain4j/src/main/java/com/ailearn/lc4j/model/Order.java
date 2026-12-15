package com.ailearn.lc4j.model;

import java.math.BigDecimal;
import java.util.List;

public record Order(String orderNo, String customer, BigDecimal amount, String status,
                    String address, List<String> items) {
}
