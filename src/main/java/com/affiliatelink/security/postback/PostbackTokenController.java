package com.affiliatelink.security.postback;

import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class PostbackTokenController {

    private final PostbackTokenService postbackTokens;

    public PostbackTokenController(PostbackTokenService postbackTokens) {
        this.postbackTokens = postbackTokens;
    }

    @PostMapping("/api/advertisers/me/postback-tokens")
    public ResponseEntity<PostbackTokenService.IssuedToken> issueToken(
            @AuthenticationPrincipal(expression = "profileId") Long advertiserId) {
        var issued = postbackTokens.issueFor(advertiserId);
        return ResponseEntity.status(HttpStatus.CREATED)
                .cacheControl(CacheControl.noStore())
                .body(issued);
    }
}
