package com.foodrescue.reservationservice.security;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j; // ⬅️ AJOUT : journaux à la place de System.out / printStackTrace
import org.springframework.lang.NonNull;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.WebAuthenticationDetailsSource;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;

@Slf4j // ⬅️ AJOUT
@Component
@RequiredArgsConstructor
public class JwtAuthenticationFilter extends OncePerRequestFilter {

    private final JwtService jwtService;

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {

        final String authHeader = request.getHeader("Authorization");
        // ⬇️ MODIFIÉ : le contenu du header (le JWT) n'est plus jamais écrit dans les logs
        log.debug("Header Authorization présent : {}", authHeader != null);

        if (authHeader == null || !authHeader.startsWith("Bearer ")) {
            log.debug("Pas de header Authorization ou format invalide.");
            filterChain.doFilter(request, response);
            return;
        }

        final String jwt = authHeader.substring(7);

        try {
            final String userEmail = jwtService.extractUsername(jwt);
            final List<SimpleGrantedAuthority> authorities = jwtService.extractAuthorities(jwt);
            log.debug("Email extrait : {} | Autorités : {}", userEmail, authorities);

            if (userEmail != null && SecurityContextHolder.getContext().getAuthentication() == null
                    && !jwtService.isTokenExpired(jwt)) {

                UsernamePasswordAuthenticationToken authToken = new UsernamePasswordAuthenticationToken(
                        userEmail,
                        null,
                        authorities
                );
                authToken.setDetails(new WebAuthenticationDetailsSource().buildDetails(request));
                SecurityContextHolder.getContext().setAuthentication(authToken);
                log.debug("Utilisateur authentifié avec succès dans le SecurityContext !");
            }
        } catch (Exception e) {
            log.warn("Erreur JWT : {}", e.getMessage()); // ⬅️ MODIFIÉ : plus de printStackTrace
        }

        filterChain.doFilter(request, response);
    }
}