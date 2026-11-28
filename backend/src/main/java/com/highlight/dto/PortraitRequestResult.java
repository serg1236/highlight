package com.highlight.dto;

/**
 * Answer to a portrait request.
 *
 * @param queued false when an existing READY portrait answers the request; true when the returned portrait is
 *               still being generated
 */
public record PortraitRequestResult(PortraitDto portrait, boolean queued) {
}
