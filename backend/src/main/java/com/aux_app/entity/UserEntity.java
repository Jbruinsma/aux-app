package com.aux_app.entity;

import java.time.Instant;

import com.aux_app.dto.users.FollowsVisibility;
import com.aux_app.dto.users.ListeningAudience;
import com.aux_app.dto.users.OnboardingStep;
import com.aux_app.dto.users.UserRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

// Maps the `users` table (see schema: users)
@Entity
@Table(name = "users")
public class UserEntity {

    @Id
    @Column(name = "user_id")
    private String userId;

    // What the API shows instead of the UUID; see PublicId
    @Column(name = "public_id", nullable = false, unique = true, length = 8)
    private String publicId;

    @Column(nullable = false, unique = true, length = 16)
    private String username;

    @Column(nullable = false, unique = true, length = 320)
    private String email;

    // BCrypt hash, stored as text (fits in 72 chars)
    @Column(name = "password_hash", nullable = false, length = 72)
    private String passwordHash;

    @Column(name = "profile_picture_url")
    private String profilePictureUrl;

    @Column(name = "banner_url")
    private String bannerUrl;

    @Column(name = "created_at")
    private Instant createdAt;

    @Column(name = "updated_at")
    private Instant updatedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "onboarding_step", nullable = false)
    private OnboardingStep onboardingStep;

    // No setter: roles are only changed by hand in the DB (see V10__user_roles.sql)
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserRole role = UserRole.USER;

    @Enumerated(EnumType.STRING)
    @Column(name = "follows_visibility", nullable = false)
    private FollowsVisibility followsVisibility = FollowsVisibility.EVERYONE;

    @Enumerated(EnumType.STRING)
    @Column(name = "listening_visibility", nullable = false)
    private ListeningAudience listeningVisibility = ListeningAudience.FRIENDS;

    @Enumerated(EnumType.STRING)
    @Column(name = "listen_along_audience", nullable = false)
    private ListeningAudience listenAlongAudience = ListeningAudience.FRIENDS;

    protected UserEntity() {}

    public UserEntity(
            String userId,
            String email,
            String passwordHash,
            OnboardingStep onboardingStep
    ) {
        this.userId = userId;
        this.publicId = PublicId.generate(PublicId.USER);
        this.email = email;
        this.username = generateBaseUsername(userId);
        this.passwordHash = passwordHash;
        this.profilePictureUrl = "/default_profile_picture.svg";
        this.createdAt = Instant.now();
        this.updatedAt = this.createdAt;
        this.onboardingStep = onboardingStep;
    }

    public String getUserId() { return userId; }
    public String getPublicId() { return publicId; }
    public String getUsername() { return username; }
    public String getEmail() { return email; }
    public String getPasswordHash() { return passwordHash; }
    public String getProfilePictureUrl() { return profilePictureUrl; }
    public String getBannerUrl() { return bannerUrl; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public OnboardingStep getOnboardingStep() { return onboardingStep; }
    public UserRole getRole() { return role; }
    public FollowsVisibility getFollowsVisibility() { return followsVisibility; }
    public ListeningAudience getListeningVisibility() { return listeningVisibility; }
    public ListeningAudience getListenAlongAudience() { return listenAlongAudience; }

    public void setListeningPrivacy(ListeningAudience listeningVisibility, ListeningAudience listenAlongAudience) {
        this.listeningVisibility = listeningVisibility;
        this.listenAlongAudience = listenAlongAudience;
        this.updatedAt = Instant.now();
    }

    public void setFollowsVisibility(FollowsVisibility followsVisibility) {
        this.followsVisibility = followsVisibility;
        this.updatedAt = Instant.now();
    }

    public void setUsername(String username) {
        this.username = username;
        this.updatedAt = Instant.now();
    }

    public void setEmail(String email) {
        this.email = email;
        this.updatedAt = Instant.now();
    }

    public void setPasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
        this.updatedAt = Instant.now();
    }

    public void setOnboardingStep(OnboardingStep onboardingStep) {
        this.onboardingStep = onboardingStep;
        this.updatedAt = Instant.now();
    }

    public void setBannerUrl(String bannerUrl) {
        this.bannerUrl = bannerUrl;
        this.updatedAt = Instant.now();
    }

    public void setProfilePictureUrl(String profilePictureUrl) {
        this.profilePictureUrl = profilePictureUrl;
        this.updatedAt = Instant.now();
    }

    private String generateBaseUsername(String userId) {
        String baseId = "aux_";
        String slice = userId.substring(0, Math.min(userId.length(), 12));
        return baseId + slice;
    }

}
