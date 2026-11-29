package com.highlight.service.support;

import com.highlight.entity.CameraFacing;
import com.highlight.entity.PanelShot;
import com.highlight.service.support.BackgroundPlanner.PanelView;
import com.highlight.service.support.BackgroundPlanner.Plan;
import com.highlight.service.support.BackgroundPlanner.Plate;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.highlight.entity.CameraFacing.BACK;
import static com.highlight.entity.CameraFacing.FRONT;
import static com.highlight.entity.CameraFacing.LEFT;
import static com.highlight.entity.CameraFacing.RIGHT;
import static com.highlight.entity.PanelShot.CLOSE_UP;
import static com.highlight.entity.PanelShot.ESTABLISHING;
import static com.highlight.entity.PanelShot.MEDIUM;
import static com.highlight.entity.PanelShot.WIDE;
import static org.junit.jupiter.api.Assertions.assertEquals;

class BackgroundPlannerTest {

	@Test
	void plan_oneRoomOneSide_drawsOnePlateAndAnchorsOnFirstPanel() {
		// given
		var panels = List.of(panel(0, 0, BACK, ESTABLISHING), panel(1, 0, null, MEDIUM), panel(2, 0, BACK, CLOSE_UP));

		// when
		var actual = BackgroundPlanner.plan(panels, 4);

		// then
		assertEquals(new Plan(List.of(new Plate(0, BACK, null)), Map.of(0, 0, 1, 0, 2, 0), Map.of(1, 0, 2, 0)),
				actual);
	}

	@Test
	void plan_leaveAndReturn_givesOtherPlaceItsOwnPlateAndReturnReusesTheRoom() {
		// given
		var panels = List.of(panel(0, 0, BACK, WIDE), panel(1, 1, BACK, WIDE), panel(2, 0, BACK, MEDIUM));

		// when
		var actual = BackgroundPlanner.plan(panels, 4);

		// then
		assertEquals(new Plan(List.of(new Plate(0, BACK, null), new Plate(1, BACK, null)), Map.of(0, 0, 1, 1, 2, 0),
				Map.of(2, 0)), actual);
	}

	@Test
	void plan_reverseShot_drawsFrontPlateFromPrimaryAndAnchorsOnlyOnSameSide() {
		// given
		var panels = List.of(panel(0, 0, BACK, ESTABLISHING), panel(1, 0, FRONT, WIDE), panel(2, 0, BACK, MEDIUM),
				panel(3, 0, FRONT, CLOSE_UP));

		// when
		var actual = BackgroundPlanner.plan(panels, 4);

		// then
		assertEquals(new Plan(List.of(new Plate(0, BACK, null), new Plate(0, FRONT, 0)), Map.of(0, 0, 1, 1, 2, 0, 3, 1),
				Map.of(2, 0, 3, 1)), actual);
	}

	@Test
	void plan_reverseCloseUpOnly_drawsNoFrontPlateAndNeverUsesBackPlate() {
		// given
		var panels = List.of(panel(0, 0, BACK, WIDE), panel(1, 0, FRONT, CLOSE_UP), panel(2, 0, LEFT, CLOSE_UP));

		// when
		var actual = BackgroundPlanner.plan(panels, 4);

		// then
		assertEquals(new Plan(List.of(new Plate(0, BACK, null)), Map.of(0, 0, 2, 0), Map.of()), actual);
	}

	@Test
	void plan_noBackSide_usesMostUsedSideAsPrimary() {
		// given
		var panels = List.of(panel(0, 0, LEFT, WIDE), panel(1, 0, RIGHT, WIDE), panel(2, 0, RIGHT, MEDIUM));

		// when
		var actual = BackgroundPlanner.plan(panels, 4);

		// then
		assertEquals(new Plan(List.of(new Plate(0, RIGHT, null), new Plate(0, LEFT, 0)), Map.of(0, 1, 1, 0, 2, 0),
				Map.of(2, 1)), actual);
	}

	@Test
	void plan_moreViewsThanLimit_keepsPrimariesAndMostUsedSidesAndFallsBack() {
		// given
		var panels = List.of(panel(0, 0, BACK, WIDE), panel(1, 1, BACK, WIDE), panel(2, 0, LEFT, WIDE),
				panel(3, 0, FRONT, WIDE), panel(4, 0, FRONT, WIDE), panel(5, 1, RIGHT, MEDIUM));

		// when
		var actual = BackgroundPlanner.plan(panels, 3);

		// then
		assertEquals(new Plan(List.of(new Plate(0, BACK, null), new Plate(1, BACK, null), new Plate(0, FRONT, 0)),
				Map.of(0, 0, 1, 1, 2, 0, 3, 2, 4, 2, 5, 1), Map.of(4, 3)), actual);
	}

	@Test
	void plan_moreLocationsThanLimit_leavesLaterLocationWithoutPlate() {
		// given
		var panels = List.of(panel(0, 0, BACK, WIDE), panel(1, 1, BACK, WIDE), panel(2, 2, BACK, WIDE));

		// when
		var actual = BackgroundPlanner.plan(panels, 2);

		// then
		assertEquals(new Plan(List.of(new Plate(0, BACK, null), new Plate(1, BACK, null)), Map.of(0, 0, 1, 1),
				Map.of()), actual);
	}

	private static PanelView panel(int index, int location, CameraFacing facing, PanelShot shot) {
		return new PanelView(index, location, facing, shot);
	}
}
