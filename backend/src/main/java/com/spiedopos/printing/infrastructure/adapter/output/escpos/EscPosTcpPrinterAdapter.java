package com.spiedopos.printing.infrastructure.adapter.output.escpos;

import com.spiedopos.printing.domain.exception.PrinterCommunicationException;
import com.spiedopos.printing.domain.model.OrderReceipt;
import com.spiedopos.printing.domain.model.ReceiptItem;
import com.spiedopos.printing.domain.port.output.ThermalPrinterPort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.Charset;
import java.time.format.DateTimeFormatter;

@Component
public class EscPosTcpPrinterAdapter implements ThermalPrinterPort {

    private static final Logger log = LoggerFactory.getLogger(EscPosTcpPrinterAdapter.class);
    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm:ss");

    private final String host;
    private final int port;
    private final int timeoutMs;
    private final int paperWidth;
    private final Charset charset;

    public EscPosTcpPrinterAdapter(
            @Value("${spiedo.hardware.thermal-printer.host:192.168.1.200}") String host,
            @Value("${spiedo.hardware.thermal-printer.port:9100}") int port,
            @Value("${spiedo.hardware.thermal-printer.timeout-ms:3000}") int timeoutMs,
            @Value("${spiedo.hardware.thermal-printer.paper-width-chars:48}") int paperWidth
    ) {
        this.host = host;
        this.port = port;
        this.timeoutMs = timeoutMs;
        this.paperWidth = paperWidth;
        this.charset = Charset.forName("CP850");
    }

    @Override
    public void printReceipt(OrderReceipt receipt) {
        log.info("Generating raw ESC/POS bytes for receipt: {}", receipt.orderNumber());

        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();

            // 1. Initialize printer
            buffer.write(EscPosCommands.INIT);

            // 2. Header (Centered)
            buffer.write(EscPosCommands.ALIGN_CENTER);
            buffer.write(EscPosCommands.BOLD_ON);
            buffer.write(EscPosCommands.DOUBLE_SIZE_ON);
            buffer.write((receipt.header().businessName() + "\n").getBytes(charset));
            buffer.write(EscPosCommands.RESET_SIZE);
            buffer.write((receipt.header().businessSubtitle() + "\n").getBytes(charset));
            buffer.write(EscPosCommands.BOLD_OFF);
            buffer.write((receipt.header().taxId() + "\n").getBytes(charset));
            buffer.write((receipt.header().address() + "\n").getBytes(charset));
            buffer.write((receipt.header().phone() + "\n").getBytes(charset));
            buffer.write(separatorLine('=').getBytes(charset));

            // 3. Order Metadata (Left aligned)
            buffer.write(EscPosCommands.ALIGN_LEFT);
            buffer.write(("ORDEN: " + receipt.orderNumber() + "  (" + receipt.channel() + ")\n").getBytes(charset));
            buffer.write(("FECHA: " + java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")) + "\n").getBytes(charset));
            buffer.write(("CLIENTE: " + receipt.customerName() + "\n").getBytes(charset));
            buffer.write(("NIT/CI:  " + receipt.customerTaxId() + "\n").getBytes(charset));
            buffer.write(separatorLine('-').getBytes(charset));

            // 4. Table Header: Cant  Descripción         Subtotal
            buffer.write(String.format("%-4s %-32s %10s\n", "CANT", "PRODUCTO", "TOTAL").getBytes(charset));
            buffer.write(separatorLine('-').getBytes(charset));

            // 5. Items
            for (ReceiptItem item : receipt.items()) {
                String name = item.name();
                if (name.length() > 32) {
                    name = name.substring(0, 32);
                }
                String line = String.format("%-4d %-32s %10.2f\n",
                        item.quantity(),
                        name,
                        item.subtotal().doubleValue());
                buffer.write(line.getBytes(charset));

                if (item.notes() != null && !item.notes().isBlank()) {
                    buffer.write(("  * " + item.notes() + "\n").getBytes(charset));
                }
            }
            buffer.write(separatorLine('-').getBytes(charset));

            // 6. Totals
            buffer.write(EscPosCommands.ALIGN_RIGHT);
            buffer.write(String.format("SUBTOTAL:   Bs %10.2f\n", receipt.subtotal().doubleValue()).getBytes(charset));
            if (receipt.discount().doubleValue() > 0) {
                buffer.write(String.format("DESCUENTO:  Bs %10.2f\n", receipt.discount().doubleValue()).getBytes(charset));
            }
            buffer.write(EscPosCommands.BOLD_ON);
            buffer.write(EscPosCommands.DOUBLE_SIZE_ON);
            buffer.write(String.format("TOTAL: Bs %8.2f\n", receipt.total().doubleValue()).getBytes(charset));
            buffer.write(EscPosCommands.RESET_SIZE);
            buffer.write(EscPosCommands.BOLD_OFF);

            // 7. Footer
            buffer.write(EscPosCommands.ALIGN_CENTER);
            buffer.write(EscPosCommands.FEED_LINE);
            buffer.write((receipt.footerMessage() + "\n").getBytes(charset));
            buffer.write(EscPosCommands.FEED_3_LINES);

            // Send byte payload over TCP socket
            sendRawBytes(buffer.toByteArray());
            log.info("Ticket successfully transmitted to printer at {}:{}", host, port);

        } catch (IOException ex) {
            log.error("Failed preparing ESC/POS byte array: {}", ex.getMessage());
            throw new PrinterCommunicationException("Error serializing ESC/POS ticket commands", ex);
        }
    }

    @Override
    public void openCashDrawer() {
        log.info("Transmitting cash drawer kick pulse to {}:{}", host, port);
        try {
            sendRawBytes(EscPosCommands.CASH_DRAWER_KICK);
        } catch (Exception ex) {
            log.warn("Could not open cash drawer via ESC/POS: {}", ex.getMessage());
        }
    }

    @Override
    public void cutPaper() {
        log.info("Transmitting cut paper command to {}:{}", host, port);
        try {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            buffer.write(EscPosCommands.FEED_3_LINES);
            buffer.write(EscPosCommands.PAPER_PARTIAL_CUT);
            sendRawBytes(buffer.toByteArray());
        } catch (Exception ex) {
            log.warn("Could not cut paper via ESC/POS: {}", ex.getMessage());
        }
    }

    @Override
    public boolean testConnection() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMs);
            return socket.isConnected();
        } catch (IOException e) {
            log.warn("Printer connection test failed to {}:{}: {}", host, port, e.getMessage());
            return false;
        }
    }

    /**
     * Raw TCP socket transport with connection timeout and automatic resource closure.
     */
    protected void sendRawBytes(byte[] data) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), timeoutMs);
            try (OutputStream os = socket.getOutputStream()) {
                os.write(data);
                os.flush();
            }
        } catch (IOException e) {
            log.warn("Hardware Warning: Could not reach thermal printer at {}:{}. (Check if printer is powered on and IP is assigned). Error: {}", host, port, e.getMessage());
            // In development without physical hardware, log warning rather than halting backend execution
            throw new PrinterCommunicationException("Cannot communicate with thermal printer at " + host + ":" + port, e);
        }
    }

    private String separatorLine(char ch) {
        return String.valueOf(ch).repeat(paperWidth) + "\n";
    }
}
