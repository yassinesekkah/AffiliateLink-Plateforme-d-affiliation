package com.affiliatelink.security.credentials;

import jakarta.persistence.*;

@Entity
@Table(name = "security_credentials")
public class Credentials {

    protected Credentials() {
    }

    public Credentials(Long profileId, String passwordHash, Role role) {
        this.profileId = profileId;
        this.passwordHash = passwordHash;
        this.role = role;
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "profile_id", nullable = false, unique = true)
    private Long profileId;

    @Column(name = "password_hash", nullable = false)
    private String passwordHash;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private Role role;

    public String getPasswordHash() {
        return passwordHash;
    }

    public Role getRole() {
        return role;
    }
}
