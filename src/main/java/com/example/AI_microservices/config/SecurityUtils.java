package com.example.AI_microservices.config;

import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.util.StringUtils;

public final class SecurityUtils {

    public static final String ANONYMOUS_USER = "anonymous";

    private SecurityUtils() {
    }

    public static String username(Authentication authentication) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || authentication instanceof AnonymousAuthenticationToken
                || !StringUtils.hasText(authentication.getName())) {
            return ANONYMOUS_USER;
        }
        return authentication.getName();
    }

    public static boolean isAuthenticatedUser(Authentication authentication) {
        return authentication != null
                && authentication.isAuthenticated()
                && !(authentication instanceof AnonymousAuthenticationToken)
                && StringUtils.hasText(authentication.getName());
    }
}
