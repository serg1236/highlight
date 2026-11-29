package com.highlight.dto;

import com.highlight.entity.PanelAspect;
import com.highlight.entity.PanelShot;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ComicPanelDto {

	private Long id;

	private int panelIndex;

	private PanelShot shot;

	private PanelAspect aspect;

	private String composition;

	/**
	 * Which wall or side of the location the camera looks at; null when unknown.
	 */
	private String cameraFacing;

	private String extras;

	private String sourceQuote;

	private Integer sourceStart;

	private Integer sourceEnd;

	private List<ComicPanelCharacterDto> characters;

	/**
	 * Dialog lines in speaking order; speech bubbles are drawn from them.
	 */
	private List<ComicPanelLineDto> lines;

	/**
	 * Every version, oldest first; show the highest READY one.
	 */
	private List<ComicPanelImageDto> images;
}
