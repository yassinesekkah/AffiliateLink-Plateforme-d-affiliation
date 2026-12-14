package com.affiliatelink.security.postback;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface PostbackTokenRepository extends JpaRepository<PostbackToken, UUID> {
}
