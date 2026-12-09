package com.spiedopos.support;

import com.spiedopos.SpiedoPosApplication;
import java.util.concurrent.CountDownLatch;
import org.springframework.boot.SpringApplication;

/** Arranque local contra la conexion privada persistente, sin PostgreSQL temporal ni fixtures. */
public final class LocalDatabase {
  public static void main(String[] args) throws Exception {
    var settings = LocalConnection.read();
    var app = new SpringApplication(SpiedoPosApplication.class, LocalDemo.DemoServerConfig.class);
    var context =
        app.run(
            "--spring.datasource.url=" + settings.url(),
            "--spring.datasource.username=" + settings.username(),
            "--spring.datasource.password=" + settings.password(),
            "--spring.flyway.baseline-on-migrate=false",
            "--spring.flyway.clean-disabled=true",
            "--server.address=127.0.0.1",
            "--server.port="
                + System.getProperty("spiedo.local.port", Integer.toString(settings.port())),
            "--spiedo.demo=false",
            "--spiedo.security.allowed-origins=http://localhost:5173,http://127.0.0.1:5173,http://localhost:5273,http://127.0.0.1:5273",
            "--server.servlet.session.cookie.secure=false");
    Runtime.getRuntime().addShutdownHook(new Thread(context::close));
    System.out.println(
        "Conexion persistente lista. Este arranque conserva productos y fotos; Ctrl+C para detener.");
    new CountDownLatch(1).await();
  }
}
