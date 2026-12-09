package com.spiedopos.printing.infrastructure.adapter.output.escpos;

/**
 * Standard ESC/POS binary command definitions for Epson/Star thermal POS printers.
 */
public final class EscPosCommands {

    private EscPosCommands() {}

    // Initialize printer
    public static final byte[] INIT = new byte[]{0x1B, 0x40}; // ESC @

    // Text formatting
    public static final byte[] BOLD_ON = new byte[]{0x1B, 0x45, 0x01}; // ESC E 1
    public static final byte[] BOLD_OFF = new byte[]{0x1B, 0x45, 0x00}; // ESC E 0
    public static final byte[] DOUBLE_HEIGHT_ON = new byte[]{0x1B, 0x21, 0x10};
    public static final byte[] DOUBLE_WIDTH_ON = new byte[]{0x1B, 0x21, 0x20};
    public static final byte[] DOUBLE_SIZE_ON = new byte[]{0x1B, 0x21, 0x30};
    public static final byte[] RESET_SIZE = new byte[]{0x1B, 0x21, 0x00};

    // Alignment
    public static final byte[] ALIGN_LEFT = new byte[]{0x1B, 0x61, 0x00}; // ESC a 0
    public static final byte[] ALIGN_CENTER = new byte[]{0x1B, 0x61, 0x01}; // ESC a 1
    public static final byte[] ALIGN_RIGHT = new byte[]{0x1B, 0x61, 0x02}; // ESC a 2

    // Feeds & Cuts
    public static final byte[] FEED_LINE = new byte[]{0x0A}; // LF
    public static final byte[] FEED_3_LINES = new byte[]{0x1B, 0x64, 0x03}; // ESC d 3
    public static final byte[] FEED_5_LINES = new byte[]{0x1B, 0x64, 0x05}; // ESC d 5
    public static final byte[] PAPER_PARTIAL_CUT = new byte[]{0x1D, 0x56, 0x42, 0x00}; // GS V 'B' 0
    public static final byte[] PAPER_FULL_CUT = new byte[]{0x1D, 0x56, 0x41, 0x00}; // GS V 'A' 0

    // Cash drawer kick pulse: Pin 2, 25ms on, 250ms off
    public static final byte[] CASH_DRAWER_KICK = new byte[]{0x1B, 0x70, 0x00, 0x19, (byte) 0xFA}; // ESC p 0 25 250
}
