package com.zapgest.backend.config;

import java.util.Arrays;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import com.zapgest.backend.security.JwtAuthenticationFilter;
import com.zapgest.backend.security.RestAccessDeniedHandler;
import com.zapgest.backend.security.RestAuthenticationEntryPoint;

@Configuration
public class SeguridadConfig {

    // Auditoria (hallazgo 8): el login es por JWT (AuthController + UsuarioRepository). Sin este bean, Spring Boot
    // crea un usuario de desarrollo en memoria y escribe su contrasena en los logs de Render. Este no autentica a nadie.
    @Bean
    public org.springframework.security.core.userdetails.UserDetailsService userDetailsService() {
        return username -> {
            throw new org.springframework.security.core.userdetails.UsernameNotFoundException("El inicio de sesión es por /api/auth/login.");
        };
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins}") String allowedOrigins) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(origin -> !origin.isEmpty())
                .toList());
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        configuration.setAllowedHeaders(Arrays.asList("Authorization", "Content-Type"));
        // El navegador solo deja leer a JavaScript los headers que se exponen aqui (total de la busqueda, HU-09)
        configuration.setExposedHeaders(Arrays.asList("X-Total-Count"));
        configuration.setAllowCredentials(false);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        return source;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            JwtAuthenticationFilter jwtAuthenticationFilter,
            RestAuthenticationEntryPoint authenticationEntryPoint,
            RestAccessDeniedHandler accessDeniedHandler) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .cors(Customizer.withDefaults())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(exceptions -> exceptions
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                        // /error debe ser publico: si no, un error real (400/404/500) que Spring
                        // reenvia a /error llega como 401 y el frontend cierra la sesion.
                        .requestMatchers("/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/usuarios/**").hasRole("DUENO")
                        .requestMatchers(HttpMethod.POST, "/api/usuarios/**").hasRole("DUENO")
                        .requestMatchers(HttpMethod.PATCH, "/api/usuarios/**").hasRole("DUENO")
                        .requestMatchers(HttpMethod.GET, "/api/calidades/**").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/calidades/**").hasRole("DUENO")
                        .requestMatchers(HttpMethod.PUT, "/api/calidades/**").hasRole("DUENO")
                        .requestMatchers(HttpMethod.GET, "/api/ubicaciones/**").authenticated()
                        .requestMatchers(HttpMethod.POST, "/api/ubicaciones/**").hasAnyRole("DUENO", "ADMIN")
                        .requestMatchers(HttpMethod.PATCH, "/api/ubicaciones/**").hasAnyRole("DUENO", "ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/ubicaciones/**").hasAnyRole("DUENO", "ADMIN")
                        // Consulta de disponibilidad y ubicacion (HU-09/HU-10): cualquier usuario con login
                        .requestMatchers(HttpMethod.GET, "/api/inventario/buscar").authenticated()
                        // HU-07: ingresar mercancia es de quien maneja el inventario
                        .requestMatchers(HttpMethod.POST, "/api/inventario/ingresos").hasAnyRole("DUENO", "ADMIN")
                        // Sprint 3: correccion de inventario (error humano), con motivo y trazabilidad
                        .requestMatchers("/api/inventario/ajustes/**").hasAnyRole("DUENO", "ADMIN")
                        // Traslados entre ubicaciones (Sprint 3): solicitar, despachar, recibir y cancelar
                        .requestMatchers(HttpMethod.GET, "/api/inventario/existencias").hasAnyRole("DUENO", "ADMIN")
                        .requestMatchers("/api/traslados/**").hasAnyRole("DUENO", "ADMIN")
                        // HU-16 Ventas (Sprint 3): registrar lo hacen los tres roles; la lista, Dueno y Admin
                        .requestMatchers(HttpMethod.POST, "/api/ventas").hasAnyRole("DUENO", "ADMIN", "VENDEDOR")
                        // Devoluciones y garantias: devuelven dinero o pares, solo Dueno y Administrador
                        .requestMatchers(HttpMethod.POST, "/api/ventas/*/posventa").hasAnyRole("DUENO", "ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/ventas/disponibles").hasAnyRole("DUENO", "ADMIN", "VENDEDOR")
                        .requestMatchers(HttpMethod.GET, "/api/ventas/**").hasAnyRole("DUENO", "ADMIN")
                        // Catalogo y opciones para el ingreso (HU-05/HU-07): solo DUENO y ADMIN, porque
                        // trae costo y precio minimo. El vendedor usa /colores, /tallas, /calidades y /inventario/buscar.
                        .requestMatchers(HttpMethod.GET, "/api/catalogo/**").hasAnyRole("DUENO", "ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/catalogo/**").hasAnyRole("DUENO", "ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/catalogo/**").hasAnyRole("DUENO", "ADMIN")
                        // HU-12/HU-13: costo y precios por variante, solo el Dueño
                        .requestMatchers("/api/variantes/**").hasRole("DUENO")
                        .anyRequest().authenticated())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }
}
