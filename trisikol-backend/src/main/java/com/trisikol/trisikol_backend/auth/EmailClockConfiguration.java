package com.trisikol.trisikol_backend.auth;

import java.time.Clock;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
public class EmailClockConfiguration {
    @Bean Clock accountEmailClock() { return Clock.systemUTC(); }
}
