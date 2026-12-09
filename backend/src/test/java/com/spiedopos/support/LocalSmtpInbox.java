package com.spiedopos.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.Session;
import jakarta.mail.internet.MimeMessage;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Pattern;

/** SMTP exclusivamente local de prueba: no retransmite correos ni publica códigos por HTTP. */
public final class LocalSmtpInbox implements AutoCloseable {
  public record Message(String to, String from, String subject, String code) {
    @Override
    public String toString() {
      return "Message[correo de prueba privado]";
    }
  }

  private final ServerSocket server;
  private final Path directory;
  private final List<Message> messages = new CopyOnWriteArrayList<>();
  private final java.util.concurrent.atomic.AtomicBoolean reject =
      new java.util.concurrent.atomic.AtomicBoolean();

  public LocalSmtpInbox(Path directory) throws IOException {
    this.directory = directory;
    if (directory != null) Files.createDirectories(directory);
    server = new ServerSocket(0, 16, InetAddress.getByName("127.0.0.1"));
    Thread.ofVirtual()
        .name("test-smtp")
        .start(
            () -> {
              while (!server.isClosed())
                try {
                  var socket = server.accept();
                  Thread.ofVirtual().start(() -> handle(socket));
                } catch (IOException ex) {
                  if (!server.isClosed()) throw new UncheckedIOException(ex);
                }
            });
  }

  public int port() {
    return server.getLocalPort();
  }

  public List<Message> messages() {
    return List.copyOf(messages);
  }

  public Path directory() {
    return directory;
  }

  public void rejectNext() {
    reject.set(true);
  }

  private void handle(Socket socket) {
    try (socket;
        var reader =
            new BufferedReader(
                new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
        var writer =
            new PrintWriter(
                new OutputStreamWriter(socket.getOutputStream(), StandardCharsets.UTF_8), true)) {
      socket.setSoTimeout(10000);
      reply(writer, "220 local.test SMTP");
      String command;
      while ((command = reader.readLine()) != null) {
        String upper = command.toUpperCase(Locale.ROOT);
        if (upper.startsWith("EHLO") || upper.startsWith("HELO")) reply(writer, "250 local.test");
        else if (upper.equals("DATA")) {
          reply(writer, "354 End with dot");
          var data = new StringBuilder();
          String line;
          while ((line = reader.readLine()) != null && !line.equals("."))
            data.append(line.startsWith("..") ? line.substring(1) : line).append("\r\n");
          if (reject.getAndSet(false)) reply(writer, "550 deliberate local test failure");
          else {
            capture(data.toString());
            reply(writer, "250 queued locally");
          }
        } else if (upper.equals("QUIT")) {
          reply(writer, "221 bye");
          break;
        } else reply(writer, "250 OK");
      }
    } catch (Exception ex) {
      /* Un cierre de la conexión de prueba no debe imprimir datos del mensaje. */
    }
  }

  private void reply(PrintWriter writer, String text) {
    writer.print(text + "\r\n");
    writer.flush();
  }

  private void capture(String raw) throws Exception {
    var message =
        new MimeMessage(
            Session.getInstance(new Properties()),
            new ByteArrayInputStream(raw.getBytes(StandardCharsets.UTF_8)));
    var match = Pattern.compile("es: ([0-9]{6})").matcher(message.getContent().toString());
    if (!match.find()) throw new IllegalArgumentException("Correo de prueba sin código.");
    var value =
        new Message(
            message.getAllRecipients()[0].toString(),
            message.getFrom()[0].toString(),
            message.getSubject(),
            match.group(1));
    messages.add(value);
    if (directory != null)
      new ObjectMapper()
          .writeValue(
              directory.resolve(UUID.randomUUID() + ".json").toFile(),
              Map.of(
                  "to",
                  value.to(),
                  "from",
                  value.from(),
                  "subject",
                  value.subject(),
                  "code",
                  value.code(),
                  "receivedAt",
                  Instant.now().toString()));
  }

  public void close() throws IOException {
    server.close();
  }
}
