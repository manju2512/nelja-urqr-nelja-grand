package com.thoogudeepa.enterprise.config;

import com.thoogudeepa.enterprise.security.JwtAuthenticationFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtFilter;
    private final AppProperties appProperties;
    private final Environment environment;

    public SecurityConfig(JwtAuthenticationFilter jwtFilter, AppProperties appProperties, Environment environment) {
        this.jwtFilter = jwtFilter;
        this.appProperties = appProperties;
        this.environment = environment;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        boolean isDev = Arrays.asList(environment.getActiveProfiles()).contains("dev");

        http
            .csrf(csrf -> csrf.disable())
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()))
            .authorizeHttpRequests(auth -> {
                auth.requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                    .requestMatchers("/api/v1/health", "/api/health", "/actuator/health", "/actuator/prometheus").permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/v1/auth/login").permitAll()
                    .requestMatchers("/api/v1/session/verify").permitAll()
                    .requestMatchers(HttpMethod.GET, "/api/v1/menu", "/api/v1/tables").permitAll()
                    .requestMatchers(HttpMethod.POST, "/api/v1/payments/webhook").permitAll();

                if (isDev) {
                    auth.requestMatchers("/h2-console/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html", "/api/v1/qr/signatures").permitAll();
                } else {
                    auth.requestMatchers("/h2-console/**").denyAll()
                        .requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").hasAnyRole("MANAGER", "ADMIN");
                }

                // Authenticated Realtime & Table-Scoped Read Routes (customers restricted to own table in service/controller)
                auth.requestMatchers("/api/v1/realtime/stream").hasAnyRole("CUSTOMER", "KITCHEN", "WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    .requestMatchers(HttpMethod.GET, "/api/v1/kds/tickets").hasAnyRole("CUSTOMER", "KITCHEN", "WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    .requestMatchers(HttpMethod.GET, "/api/v1/pings", "/api/v1/settlement/session").hasAnyRole("CUSTOMER", "WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    // Authenticated Customer & Staff Mutation Routes
                    .requestMatchers(HttpMethod.POST, "/api/v1/orders", "/api/v1/orders/*/items", "/api/v1/pings").hasAnyRole("CUSTOMER", "WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    .requestMatchers(HttpMethod.POST, "/api/v1/payments/initiate", "/api/v1/payments/verify").hasAnyRole("CUSTOMER", "WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    .requestMatchers(HttpMethod.GET, "/api/v1/payments/verify").hasAnyRole("CUSTOMER", "WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    .requestMatchers(HttpMethod.POST, "/api/v1/session/transfer").hasAnyRole("CUSTOMER", "WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    .requestMatchers(HttpMethod.GET, "/api/v1/orders").hasAnyRole("KITCHEN", "WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    // Strict Staff-Only Operations
                    .requestMatchers(HttpMethod.POST, "/api/v1/pings/*/resolve").hasAnyRole("WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    .requestMatchers(HttpMethod.POST, "/api/v1/settlement/session").hasAnyRole("WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    .requestMatchers("/api/v1/kds/**").hasAnyRole("KITCHEN", "WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    .requestMatchers("/api/v1/tables/**").hasAnyRole("WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    .requestMatchers("/api/v1/payments/manual").hasAnyRole("WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    .requestMatchers("/api/v1/receipts/**").hasAnyRole("CUSTOMER", "WAITER", "CAPTAIN", "MANAGER", "ADMIN")
                    .requestMatchers("/api/v1/qr/signatures").hasAnyRole("MANAGER", "ADMIN")
                    .requestMatchers("/api/v1/manager/**").hasAnyRole("MANAGER", "ADMIN")
                    .requestMatchers("/api/v1/venue/reset").hasRole("ADMIN")
                    .anyRequest().authenticated();
            })
            .addFilterBefore(jwtFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = appProperties.getCors().getAllowedOrigins();
        config.setAllowedOriginPatterns(origins.stream().filter(o -> !"*".equals(o)).toList());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
