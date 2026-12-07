package com.b0atyguide.path;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Map;
import net.runelite.api.Client;
import net.runelite.api.GroundObject;
import net.runelite.api.ObjectComposition;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;
import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PathTrackerEntryTest
{
	@Test
	public void openingAFloorTrapdoorIsNotACrossing() throws Exception
	{
		assertFalse(isEntry(GroundObject.class, actions("Open")));
	}

	@Test
	public void floorObjectsCanStillOfferAnExplicitCrossing() throws Exception
	{
		assertTrue(isEntry(GroundObject.class, actions("Cross")));
		assertTrue(isEntry(GroundObject.class, actions("Open", "Cross")));
	}

	@Test
	public void floorObjectChecksCrossingActionsOnBothDefinitions() throws Exception
	{
		assertFalse(isEntry(GroundObject.class, transformed("Inspect", "Open")));
		assertTrue(isEntry(GroundObject.class, transformed("Open", "Cross")));
		assertTrue(isEntry(GroundObject.class, transformed("Cross", "Inspect")));
	}

	@Test
	public void wallGateCanBeOpenedUnlessItsLiveStateIsAlreadyOpen() throws Exception
	{
		assertTrue(isEntry(WallObject.class, actions("Open")));
		assertTrue(isEntry(WallObject.class, transformed("Open", "Inspect")));
		assertFalse(isEntry(WallObject.class, transformed("Open", "Close")));
	}

	private static ObjectComposition actions(String... actions)
	{
		return stub(ObjectComposition.class, Map.of("getId", 2, "getActions", actions));
	}

	private static ObjectComposition transformed(String rawAction, String liveAction)
	{
		return stub(ObjectComposition.class, Map.of(
			"getId", 1, "getActions", new String[]{rawAction},
			"getImpostorIds", new int[]{2}, "getImpostor", actions(liveAction)));
	}

	private static boolean isEntry(Class<? extends TileObject> type, ObjectComposition definition)
		throws ReflectiveOperationException
	{
		PathTracker tracker = new PathTracker();
		Field client = PathTracker.class.getDeclaredField("client");
		client.setAccessible(true);
		client.set(tracker, stub(Client.class, Map.of("getObjectDefinition", definition)));
		return tracker.isActionableEntry(stub(type, Map.of("getId", definition.getId())));
	}

	private static <T> T stub(Class<T> type, Map<String, Object> getters)
	{
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
			(proxy, method, args) -> getters.get(method.getName())));
	}
}
