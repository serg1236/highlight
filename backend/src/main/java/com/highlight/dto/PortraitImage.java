package com.highlight.dto;

/**
 * Image bytes of a READY portrait.
 */
public record PortraitImage(byte[] bytes, String mimeType) {
}
