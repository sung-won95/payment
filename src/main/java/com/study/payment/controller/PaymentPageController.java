package com.study.payment.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

@Controller
public class PaymentPageController {

    @GetMapping("/payment")
    public String paymentPage(@RequestParam(required = false) Long productId) {
        return "forward:/payment.html" + (productId != null ? "?productId=" + productId : "");
    }
}
