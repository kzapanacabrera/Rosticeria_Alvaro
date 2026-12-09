package com.spiedopos.platform;

import org.springframework.boot.web.embedded.tomcat.*;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.context.annotation.*;

/** El mismo transporte funciona en el JAR y en el arranque local de Windows. */
@Configuration(proxyBeanMethods = false)
public class WebApplicationConfig {
  @Bean
  WebServerFactoryCustomizer<TomcatServletWebServerFactory> portableHttp() {
    return factory -> factory.setProtocol("org.apache.coyote.http11.Http11Nio2Protocol");
  }
}
