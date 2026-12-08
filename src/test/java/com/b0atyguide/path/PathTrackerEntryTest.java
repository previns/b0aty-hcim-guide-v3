package com.b0atyguide.path;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PathTrackerEntryTest
{
	@Test
	public void openingAFloorTrapdoorIsNotACrossing()
	{
		assertFalse(PathTracker.crossingActions(true).contains("Open"));
	}

	@Test
	public void openingAWallGateIsACrossing()
	{
		assertTrue(PathTracker.crossingActions(false).contains("Open"));
	}

	@Test
	public void floorObjectsCanOfferAnExplicitCrossing()
	{
		assertTrue(PathTracker.crossingActions(true).contains("Cross"));
	}
}
