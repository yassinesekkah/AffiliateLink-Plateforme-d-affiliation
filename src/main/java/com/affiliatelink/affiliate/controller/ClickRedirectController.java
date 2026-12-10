package com.affiliatelink.affiliate.controller;

import com.affiliatelink.affiliate.service.ClickService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class ClickRedirectController {

    private final ClickService clickService;

    public ClickRedirectController(ClickService clickService) {
        this.clickService = clickService;
    }

    @GetMapping("/r/{code}")
    public ResponseEntity<Void> redirect(@PathVariable("code") String code,
                                         HttpServletRequest request) {
        var destination = clickService.registerClick(code, request.getRemoteAddr());

        return ResponseEntity.status(HttpStatus.FOUND)
                .location(destination)
                .cacheControl(CacheControl.noStore())
                .build();
    }
}