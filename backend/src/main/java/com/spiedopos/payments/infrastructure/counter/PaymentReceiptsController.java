package com.spiedopos.payments.infrastructure.counter;

import com.spiedopos.identity.api.CurrentAccess;
import com.spiedopos.platform.api.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.UUID;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/v1/payments/administration/{branch}/receipts")
public class PaymentReceiptsController {
  private final PaymentReceipts files;
  private final CurrentAccess access;

  public PaymentReceiptsController(PaymentReceipts files, CurrentAccess access) {
    this.files = files;
    this.access = access;
  }

  private CurrentAccess.Scope scope(String branch, Long user, HttpSession session) {
    var s = access.selected(user, session);
    if (s.branchId() != Values.id(branch))
      throw new BusinessException(BusinessException.Kind.FORBIDDEN, "Vuelve a elegir el local.");
    return s;
  }

  @PostMapping(consumes = "multipart/form-data")
  public PaymentReceipts.Uploaded upload(
      @PathVariable String branch,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session,
      @RequestParam MultipartFile file)
      throws IOException {
    var selected = scope(branch, user, session);
    try {
      return files.upload(selected, file.getOriginalFilename(), file.getBytes());
    } catch (IOException ex) {
      throw BusinessException.invalid(
          "El archivo está dañado o incompleto. Selecciona otro PDF o imagen.");
    }
  }

  @GetMapping("/{id}")
  public ResponseEntity<byte[]> download(
      @PathVariable String branch,
      @PathVariable UUID id,
      @AuthenticationPrincipal(expression = "id") Long user,
      HttpSession session) {
    var f = files.get(scope(branch, user, session), id);
    return ResponseEntity.ok()
        .contentType(MediaType.parseMediaType(f.type()))
        .header("Cache-Control", "no-store")
        .header("X-Content-Type-Options", "nosniff")
        .header("Content-Security-Policy", "sandbox; default-src 'none'")
        .header(
            "Content-Disposition",
            ContentDisposition.attachment()
                .filename(f.name(), java.nio.charset.StandardCharsets.UTF_8)
                .build()
                .toString())
        .body(f.bytes());
  }
}
