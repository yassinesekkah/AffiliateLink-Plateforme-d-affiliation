package com.affiliatelink;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@SpringBootApplication
@ConfigurationPropertiesScan
public class AffiliateLinkApplication {

    public static void main(String[] args) {
        SpringApplication.run(AffiliateLinkApplication.class, args);
    }
}
