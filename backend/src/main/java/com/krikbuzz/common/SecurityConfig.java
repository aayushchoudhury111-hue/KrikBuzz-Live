package com.krikbuzz.common;
import com.krikbuzz.auth.JwtFilter;
import org.springframework.context.annotation.*;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import tools.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.Map;
@Configuration @EnableMethodSecurity
public @org.springframework.security.config.annotation.web.configuration.EnableWebSecurity class SecurityConfig {
 @Bean PasswordEncoder passwordEncoder(){return new BCryptPasswordEncoder();}
 @Bean SecurityFilterChain filterChain(HttpSecurity http,JwtFilter jwt,ObjectMapper json) throws Exception {return http.csrf(c->c.disable()).sessionManagement(s->s.sessionCreationPolicy(SessionCreationPolicy.STATELESS)).authorizeHttpRequests(a->a.requestMatchers(HttpMethod.GET,"/","/index.html","/assets/**","/favicon.ico","/*.svg","/*.png","/*.js","/*.webmanifest").permitAll().requestMatchers(HttpMethod.GET,"/api/push/config").permitAll().requestMatchers("/ws","/error","/api/health","/api/auth/**","/api/matches","/api/matches/*","/api/matches/*/balls","/api/matches/*/scorecard").permitAll().requestMatchers(HttpMethod.GET,"/api/matches/*/leaderboard","/api/matches/*/chat").permitAll().requestMatchers("/api/matches/*/simulate").hasRole("ADMIN").anyRequest().authenticated()).exceptionHandling(e->e.authenticationEntryPoint((request,response,exception)->{response.setStatus(401);response.setContentType("application/json");response.setCharacterEncoding(StandardCharsets.UTF_8.name());json.writeValue(response.getOutputStream(),Map.of("error","UNAUTHORIZED","message","Authentication required"));}).accessDeniedHandler((request,response,exception)->{response.setStatus(403);response.setContentType("application/json");response.setCharacterEncoding(StandardCharsets.UTF_8.name());json.writeValue(response.getOutputStream(),Map.of("error","FORBIDDEN","message","Access denied"));})).addFilterBefore(jwt,UsernamePasswordAuthenticationFilter.class).build();}
 @Bean AuthenticationManager authenticationManager(AuthenticationConfiguration c)throws Exception{return c.getAuthenticationManager();}
}
