package pe.utec.consular.gateway.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpServletResponseWrapper;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.http.client.ClientHttpRequestFactory;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

/**
 * Configuración global de CORS y cliente HTTP 1.1 en el API Gateway.
 * <p>El {@link CorsFilter} del Gateway actúa como única autoridad CORS hacia el navegador
 * ({@code http://localhost:4200}) y el filtro posterior omite cabeceras {@code Access-Control-*}
 * y {@code X-Correlation-Id} duplicadas que provengan de los microservicios internos.
 */
@Configuration
public class GatewayCorsConfig {

    @Bean
    public ClientHttpRequestFactory gatewayClientHttpRequestFactory() {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(3))
                .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(httpClient);
        factory.setReadTimeout(Duration.ofSeconds(5));
        return factory;
    }

    @Bean
    public FilterRegistrationBean<CorsFilter> corsFilterRegistration() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of("http://localhost:4200"));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setExposedHeaders(List.of("X-Correlation-Id", "Location"));
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);

        FilterRegistrationBean<CorsFilter> registration = new FilterRegistrationBean<>(new CorsFilter(source));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 2);
        return registration;
    }

    @Bean
    public FilterRegistrationBean<OncePerRequestFilter> downstreamCorsStripFilterRegistration() {
        OncePerRequestFilter filter = new OncePerRequestFilter() {
            @Override
            protected void doFilterInternal(HttpServletRequest request,
                                            HttpServletResponse response,
                                            FilterChain filterChain) throws ServletException, IOException {
                HttpServletResponseWrapper wrapper = new HttpServletResponseWrapper(response) {
                    private boolean debeOmitirse(String name) {
                        if (name == null) {
                            return false;
                        }
                        String lower = name.toLowerCase(Locale.ROOT);
                        return lower.startsWith("access-control-")
                                || lower.equals("x-correlation-id");
                    }

                    @Override
                    public void addHeader(String name, String value) {
                        if (!debeOmitirse(name)) {
                            super.addHeader(name, value);
                        }
                    }

                    @Override
                    public void setHeader(String name, String value) {
                        if (!debeOmitirse(name)) {
                            super.setHeader(name, value);
                        }
                    }
                };
                filterChain.doFilter(request, wrapper);
            }
        };

        FilterRegistrationBean<OncePerRequestFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 3);
        return registration;
    }
}
