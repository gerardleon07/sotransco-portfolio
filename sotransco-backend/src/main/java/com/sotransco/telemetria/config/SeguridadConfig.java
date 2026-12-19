// src/main/java/com/sotransco/telemetria/config/SeguridadConfig.java
package com.sotransco.telemetria.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
public class SeguridadConfig {

    @Bean
    public PasswordEncoder passwordEncoder() {
        // BCrypt genera una sal (salt) aleatoria internamente para cada contraseña,
        // lo que significa que el hash de "12345" cambiará cada vez que se encripte,
        // protegiendo tu SQLite contra ataques de tablas arcoíris (Rainbow Tables).
        return new BCryptPasswordEncoder();
    }
}
