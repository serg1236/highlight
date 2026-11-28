package com.highlight.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/**
 * Art style text added to every image prompt. The style with the lowest id is the one in use.
 */
@Entity
@Table(name = "image_style")
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ImageStyle {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Column(nullable = false)
	private String name;

	@Column(nullable = false)
	private String prompt;

	@CreationTimestamp
	@Column(updatable = false)
	private Instant createdAt;
}
