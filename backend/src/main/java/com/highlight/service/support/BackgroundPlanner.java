package com.highlight.service.support;

import com.highlight.entity.CameraFacing;
import com.highlight.entity.PanelShot;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Decides which empty-location plates a comic draws and which plate and earlier panel each panel is drawn with, so a
 * panel never gets a reference that shows another place or the opposite side of its room.
 * <p>
 * A view is a location seen from one side. Every location gets a primary plate: its back wall when any panel faces
 * it (or does not say), else its most used side. Other sides get a plate drawn from the primary when a panel wider
 * than a close-up shows them, most used first, up to the limit; primaries come first. A panel uses the plate of its
 * view; without one it uses its location's primary unless that shows the opposite side, else none. The anchor of a
 * panel is the first non-close-up panel of its view (the first panel when all are close-ups); the anchor itself has
 * none, so drawing the anchors first and then the rest is enough.
 */
public final class BackgroundPlanner {

	private BackgroundPlanner() {
	}

	/**
	 * @param facing the side the camera faces; null when the script did not say
	 */
	public record PanelView(int panelIndex, int locationIndex, CameraFacing facing, PanelShot shot) {
	}

	/**
	 * @param primaryPlate index in the plan's plates of the plate this one is drawn from; null for a primary plate
	 */
	public record Plate(int locationIndex, CameraFacing facing, Integer primaryPlate) {
	}

	/**
	 * @param plates        the plates to draw, primaries first
	 * @param plateByPanel  index of the plate each panel is drawn with, by panel index; absent for none
	 * @param anchorByPanel index of the panel each panel is drawn after, by panel index; absent for none
	 */
	public record Plan(List<Plate> plates, Map<Integer, Integer> plateByPanel, Map<Integer, Integer> anchorByPanel) {
	}

	private record View(int locationIndex, CameraFacing facing) {
	}

	public static Plan plan(List<PanelView> panels, int maxPlates) {
		var primaries = primaryFacings(panels);
		var viewByPanel = new LinkedHashMap<Integer, View>();
		panels.forEach(panel -> viewByPanel.put(panel.panelIndex(), view(panel, primaries)));
		var plates = plates(panels, primaries, viewByPanel, maxPlates);
		var plateIndex = new HashMap<View, Integer>();
		for (var i = 0; i < plates.size(); i++) {
			plateIndex.put(new View(plates.get(i).locationIndex(), plates.get(i).facing()), i);
		}
		var plateByPanel = new HashMap<Integer, Integer>();
		viewByPanel.forEach((panelIndex, view) -> {
			var plate = plateIndex.get(view);
			if (plate == null) {
				var primaryFacing = primaries.get(view.locationIndex());
				var primary = plateIndex.get(new View(view.locationIndex(), primaryFacing));
				plate = primary != null && view.facing() != primaryFacing.opposite() ? primary : null;
			}
			if (plate != null) {
				plateByPanel.put(panelIndex, plate);
			}
		});
		return new Plan(plates, plateByPanel, anchors(panels, viewByPanel));
	}

	/**
	 * The primary side of each location: BACK when a panel faces it or does not say, else the most used side, the
	 * earliest on a tie.
	 */
	private static Map<Integer, CameraFacing> primaryFacings(List<PanelView> panels) {
		var byLocation = panels.stream().collect(Collectors.groupingBy(PanelView::locationIndex, LinkedHashMap::new,
				Collectors.toList()));
		var primaries = new HashMap<Integer, CameraFacing>();
		byLocation.forEach((location, members) -> {
			if (members.stream().anyMatch(panel -> panel.facing() == null || panel.facing() == CameraFacing.BACK)) {
				primaries.put(location, CameraFacing.BACK);
				return;
			}
			var counts = members.stream().collect(Collectors.groupingBy(PanelView::facing, LinkedHashMap::new,
					Collectors.counting()));
			primaries.put(location, counts.entrySet().stream()
					.max(Map.Entry.<CameraFacing, Long>comparingByValue())
					.map(Map.Entry::getKey)
					.orElse(CameraFacing.BACK));
		});
		return primaries;
	}

	private static View view(PanelView panel, Map<Integer, CameraFacing> primaries) {
		return new View(panel.locationIndex(), panel.facing() == null ? primaries.get(panel.locationIndex())
				: panel.facing());
	}

	private static List<Plate> plates(List<PanelView> panels, Map<Integer, CameraFacing> primaries,
									  Map<Integer, View> viewByPanel, int maxPlates) {
		var plates = new ArrayList<Plate>();
		var locations = panels.stream().map(PanelView::locationIndex).distinct().toList();
		var primaryIndex = new HashMap<Integer, Integer>();
		for (var location : locations) {
			if (plates.size() == maxPlates) {
				break;
			}
			primaryIndex.put(location, plates.size());
			plates.add(new Plate(location, primaries.get(location), null));
		}
		var counts = viewByPanel.values().stream().collect(Collectors.groupingBy(Function.identity(),
				LinkedHashMap::new, Collectors.counting()));
		var shown = panels.stream()
				.filter(panel -> panel.shot() != PanelShot.CLOSE_UP)
				.map(panel -> viewByPanel.get(panel.panelIndex()))
				.filter(view -> view.facing() != primaries.get(view.locationIndex()))
				.filter(view -> primaryIndex.containsKey(view.locationIndex()))
				.distinct()
				.sorted(Comparator.comparing(counts::get, Comparator.reverseOrder()))
				.toList();
		for (var view : shown) {
			if (plates.size() == maxPlates) {
				break;
			}
			plates.add(new Plate(view.locationIndex(), view.facing(), primaryIndex.get(view.locationIndex())));
		}
		return plates;
	}

	private static Map<Integer, Integer> anchors(List<PanelView> panels, Map<Integer, View> viewByPanel) {
		var byView = panels.stream()
				.sorted(Comparator.comparingInt(PanelView::panelIndex))
				.collect(Collectors.groupingBy(panel -> viewByPanel.get(panel.panelIndex()), LinkedHashMap::new,
						Collectors.toList()));
		var anchors = new HashMap<Integer, Integer>();
		byView.values().forEach(members -> {
			var anchor = members.stream().filter(panel -> panel.shot() != PanelShot.CLOSE_UP).findFirst()
					.orElse(members.getFirst()).panelIndex();
			members.stream().map(PanelView::panelIndex).filter(index -> index != anchor)
					.forEach(index -> anchors.put(index, anchor));
		});
		return anchors;
	}
}
