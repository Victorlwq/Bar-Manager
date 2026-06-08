package org.example.config;

import org.example.service.TokenService;
import org.example.service.UserService;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private final UserService userService;
    private final TokenService tokenService;

    public SecurityConfig(UserService userService, TokenService tokenService) {
        this.userService = userService;
        this.tokenService = tokenService;
    }

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        ApiTokenFilter apiTokenFilter = new ApiTokenFilter(tokenService, userService);

        http
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/register", "/login", "/css/**", "/js/**", "/uploads/**").permitAll()
                .requestMatchers("/api/auth/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/profile/*").permitAll()
                .requestMatchers(HttpMethod.GET, "/profile/*").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/tables/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/tables/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/marketing/list").permitAll()
                .requestMatchers(HttpMethod.GET, "/marketing/list").permitAll()
                .requestMatchers("/tables/manage/**").hasAnyRole("ADMIN", "MARKETER")
                .requestMatchers("/api/admin/**").hasRole("ADMIN")
                .requestMatchers("/admin/**").hasRole("ADMIN")
                .requestMatchers("/marketing/players").authenticated()
                .requestMatchers("/api/marketing/**").authenticated()
                .requestMatchers("/marketing/**").hasAnyRole("MARKETER", "ADMIN")
                .requestMatchers("/api/profile/**").authenticated()
                .requestMatchers("/profile/**").authenticated()
                .requestMatchers("/api/tables/**").authenticated()
                .requestMatchers("/tables/**").authenticated()
                .anyRequest().authenticated()
            )
            .formLogin(form -> form
                .loginPage("/login")
                .defaultSuccessUrl("/home", true)
                .permitAll()
            )
            .logout(logout -> logout
                .logoutSuccessUrl("/")
                .permitAll()
            )
            .csrf(csrf -> csrf.disable())
            .addFilterBefore(apiTokenFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
