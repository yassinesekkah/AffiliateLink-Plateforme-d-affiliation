package com.affiliatelink.security.authentication;

import com.affiliatelink.security.postback.PostbackTokenService;
import io.jsonwebtoken.JwtException;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpHeaders;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetailsChecker;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.authentication.AccountStatusUserDetailsChecker;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.security.web.util.matcher.RequestMatcher;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

public final class JwtAuthenticationFilter extends OncePerRequestFilter {
    private final JwtService jwtService;
    private final UserDetailsService users;
    private final AuthenticationEntryPoint entryPoint;
    private final PostbackTokenService postbackTokens;
    private final RequestMatcher postbackRequest;
    private final UserDetailsChecker accountStatus = new AccountStatusUserDetailsChecker();

    public JwtAuthenticationFilter(JwtService jwtService, UserDetailsService users,
                                   AuthenticationEntryPoint entryPoint, PostbackTokenService postbackTokens,
                                   RequestMatcher postbackRequest) {
        this.jwtService = jwtService;
        this.users = users;
        this.entryPoint = entryPoint;
        this.postbackTokens = postbackTokens;
        this.postbackRequest = postbackRequest;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String authorization = request.getHeader(HttpHeaders.AUTHORIZATION);
        if (authorization == null || !authorization.regionMatches(true, 0, "Bearer ", 0, 7)) {
            filterChain.doFilter(request, response);
            return;
        }

        String token = authorization.substring(7);
        try {
            if (postbackRequest.matches(request)) {
                Long advertiserId = postbackTokens.authenticate(token);
                setAuthentication(request, UsernamePasswordAuthenticationToken.authenticated(advertiserId, null,
                        List.of(new SimpleGrantedAuthority(PostbackTokenService.WRITE_AUTHORITY))));
            } else {
                String email = jwtService.extractUsername(token);
                if (SecurityContextHolder.getContext().getAuthentication() == null) {
                    var user = users.loadUserByUsername(email);
                    accountStatus.check(user);
                    setAuthentication(request, UsernamePasswordAuthenticationToken.authenticated(
                            user, null, user.getAuthorities()));
                }
            }
        } catch (JwtException | IllegalArgumentException | AuthenticationException exception) {
            SecurityContextHolder.clearContext();
            entryPoint.commence(request, response, new BadCredentialsException("Access token refused", exception));
            return;
        }
        filterChain.doFilter(request, response);
    }

    private void setAuthentication(HttpServletRequest request, UsernamePasswordAuthenticationToken authentication) {
        authentication.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(authentication);
        SecurityContextHolder.setContext(context);
    }
}
