package com.affiliatelink.security.registration.controller;

import com.affiliatelink.profile.dto.AdvertierResponse;
import com.affiliatelink.profile.dto.CreatePublisherResponse;
import com.affiliatelink.security.registration.dto.AdvertiserRegistrationRequest;
import com.affiliatelink.security.registration.dto.PublisherRegistrationRequest;
import com.affiliatelink.security.registration.service.RegistrationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class RegistrationController {

    private final RegistrationService registrationService;

    public RegistrationController(RegistrationService registrationService){
        this.registrationService = registrationService;
    }

    @PostMapping("/api/advertisers")
    public ResponseEntity<AdvertierResponse> createAdvertiser (@Valid @RequestBody AdvertiserRegistrationRequest request){

        AdvertierResponse response = registrationService.registerAdvertiser(request);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(response);
    }

    @PostMapping("/api/publishers")
    public ResponseEntity<CreatePublisherResponse> createPublisher(@Valid @RequestBody PublisherRegistrationRequest request){

        CreatePublisherResponse response = registrationService.registerPublisher(request);

        return ResponseEntity.status(HttpStatus.CREATED)
                .body(response);
    }
}
