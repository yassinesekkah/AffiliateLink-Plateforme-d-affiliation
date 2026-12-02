package com.affiliatelink.security.registration;

import com.affiliatelink.profile.dto.AdvertierResponse;
import com.affiliatelink.profile.dto.AdvertiserRequest;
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
}
