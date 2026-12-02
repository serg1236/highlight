package com.highlight.dto;

import com.highlight.entity.CameraFacing;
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
	 * Index of the comic's location the panel shows.
	 */
	private int locationIndex;

	/**
	 * Which side of the location the camera looks at; null when unknown.
	 */
	private CameraFacing cameraFacing;

	/**
	 * The background plate the panel is drawn with; null when no plate shows its view.
	 */
	private Long backgroundId;

	private String extras;

	private String sourceQuote;

	private Integer sourceStart;

	private Integer sourceEnd;

	/**
	 * Narrator's passage spoken before the panel's dialog; never lettered. Null when there is none.
	 */
	private String narration;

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
