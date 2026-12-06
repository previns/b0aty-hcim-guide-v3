/*
 * Copyright (c) 2026, Previn <https://github.com/previns>
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT OWNER OR CONTRIBUTORS BE LIABLE FOR
 * ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES
 * (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES;
 * LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON
 * ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
 * (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */
package com.b0atyguide.bank;

import com.b0atyguide.B0atyGuideConfig;
import java.util.ArrayList;
import java.util.List;
import javax.inject.Inject;
import javax.inject.Singleton;
import net.runelite.api.Client;
import net.runelite.api.ScriptEvent;
import net.runelite.api.gameval.InterfaceID;
import net.runelite.api.gameval.SoundEffectID;
import net.runelite.api.gameval.SpriteID;
import net.runelite.api.gameval.VarClientID;
import net.runelite.api.vars.InputType;
import net.runelite.api.widgets.JavaScriptCallback;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.plugins.bank.BankSearch;

/**
 * A green button at the top of the bank that shows what the current bank
 * needs: one click instead of typing {@code bank27} into the search box.
 *
 * <p>It sits one button to the left of Quest Helper's, the blue one that shows
 * a quest's items, and is drawn the same way on purpose -- the two answer the
 * same question for two different lists. The place is fixed rather than worked
 * out from where Quest Helper's button is. The plugins add their buttons in no
 * particular order, and looking first put this one on top of Quest Helper's
 * whenever it lost the race.
 *
 * <p>A click runs the bank's own search with the guide's query, so the
 * filtering is {@link GuideBankSearch}, the same code that answers a typed
 * {@code bank27}. That is what keeps it working without Bank Tags. It also
 * means there is no tab state to keep in step with anything: opening a search
 * already closes a Bank Tags tab and Quest Helper's tab.
 *
 * <p>The widgets are looked up by name every time, never held. The first
 * version held them and added the button when the bank loaded, and in testing
 * the menu listed "View guide items" twice: a second button had got in. Looking
 * them up means there is only ever one, however often this runs, and it also
 * covers the plugin restarting with the bank open.
 *
 * <p>Everything here runs on the client thread.
 */
@Singleton
public class GuideBankButton
{
	/** The menu target. Quest Helper's button is called "quest-helper". */
	private static final String NAME = "B0aty guide";

	/** Named only so it can be found again. It has no actions, so no menu entry. */
	private static final String ICON_NAME = "B0aty guide icon";

	private static final String ACTION = "View guide items";

	/**
	 * Quest Helper's button is 25 px square at (408, 5) in the bank frame. This
	 * one is the same size, a button and a 3 px gap to its left.
	 */
	private static final int SIZE = 25;
	private static final int X = 408 - SIZE - 3;
	private static final int Y = 5;

	/** Inset of the icon inside the square, as Quest Helper insets its own. */
	private static final int ICON_INSET = 3;

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private BankSearch bankSearch;

	@Inject
	private B0atyGuideConfig config;

	@Inject
	private WithdrawTracker withdrawTracker;

	/**
	 * Add, hide or light the button to match the bank, the step and the
	 * settings. Cheap enough to call on every bank layout.
	 */
	public void refresh()
	{
		final Widget frame = bankFrame();
		if (frame == null)
		{
			return;
		}

		Widget background = null;
		Widget icon = null;
		for (Widget widget : ours(frame))
		{
			if (background == null && NAME.equals(widget.getName()))
			{
				background = widget;
			}
			else if (icon == null && ICON_NAME.equals(widget.getName()))
			{
				icon = widget;
			}
			else
			{
				// A copy left by an earlier start. Hidden, because a widget
				// cannot be taken out of the frame without rebuilding it.
				widget.setHidden(true);
			}
		}

		// Nothing to show when bank-number search is off -- the button is that
		// search -- or when the current step is not at a bank with a list.
		final boolean show = config.showBankButton() && config.registerBankTags() && query() != null;
		if (!show)
		{
			if (background != null)
			{
				background.setHidden(true);
			}
			if (icon != null)
			{
				icon.setHidden(true);
			}
			return;
		}

		if (background == null)
		{
			background = graphic(frame, NAME, SIZE, X, Y);
			background.setAction(0, ACTION);
			background.setHasListener(true);
		}
		if (icon == null)
		{
			icon = graphic(frame, ICON_NAME, SIZE - 2 * ICON_INSET, X + ICON_INSET, Y + ICON_INSET);
			icon.setSpriteId(SpriteID.AchievementDiaryIcons.GREEN_ACHIEVEMENT_DIARIES);
		}

		// Set every time, not only when created: after a restart the widget
		// can still hold the listener of the instance that was shut down.
		background.setOnOpListener((JavaScriptCallback) this::onClick);
		background.setSpriteId(isSearching()
			? SpriteID.Miscgraphics3.UNKNOWN_BUTTON_SQUARE_SMALL_SELECTED
			: SpriteID.Miscgraphics3.UNKNOWN_BUTTON_SQUARE_SMALL);
		background.setHidden(false);
		icon.setHidden(false);
		background.revalidate();
		icon.revalidate();
	}

	/**
	 * Take the button away and close the guide's search if it is open.
	 *
	 * <p>Deferred: shutDown() runs on the event thread, and widgets belong to
	 * the client thread.
	 */
	public void remove()
	{
		clientThread.invokeLater(() ->
		{
			final Widget frame = bankFrame();
			if (frame == null)
			{
				return;
			}
			if (isSearching())
			{
				bankSearch.reset(true);
			}
			for (Widget widget : ours(frame))
			{
				widget.setHidden(true);
			}
		});
	}

	private void onClick(ScriptEvent event)
	{
		final String query = query();
		if (query == null)
		{
			return;
		}
		client.playSoundEffect(SoundEffectID.INTERFACE_SELECT1);

		// Later, not now. This click is delivered from inside a client script,
		// and the bank's search scripts cannot run from within another one.
		clientThread.invokeLater(() ->
		{
			if (isSearching())
			{
				// A second click closes it, as Quest Helper's button does.
				bankSearch.reset(true);
				return;
			}

			// What typing it would do: open the search box, put the text in
			// it, lay the bank out again. The chatbox line is set by hand
			// because nothing was typed to draw it.
			bankSearch.initSearch();
			client.setVarcStrValue(VarClientID.MESLAYERINPUT, query);
			final Widget typed = client.getWidget(InterfaceID.Chatbox.MES_TEXT2);
			if (typed != null)
			{
				typed.setText(query + "*");
			}
			bankSearch.layoutBank();
		});
	}

	/** Whether the bank is already showing the search this button would open. */
	private boolean isSearching()
	{
		final String query = query();
		return query != null
			&& client.getVarcIntValue(VarClientID.MESLAYERMODE) == InputType.SEARCH.getType()
			&& query.equals(client.getVarcStrValue(VarClientID.MESLAYERINPUT));
	}

	/** "bank27" for the bank the current step is at, or null. */
	private String query()
	{
		return withdrawTracker.getBankTag();
	}

	/** The open bank's frame, or null when the bank is closed. */
	private Widget bankFrame()
	{
		final Widget frame = client.getWidget(InterfaceID.Bankmain.UNIVERSE);
		return frame == null || frame.isHidden() ? null : frame;
	}

	/** This plugin's widgets in the bank frame, oldest first. */
	private static List<Widget> ours(Widget frame)
	{
		final List<Widget> found = new ArrayList<>();
		final Widget[] children = frame.getDynamicChildren();
		if (children == null)
		{
			return found;
		}
		for (Widget child : children)
		{
			if (child != null && (NAME.equals(child.getName()) || ICON_NAME.equals(child.getName())))
			{
				found.add(child);
			}
		}
		return found;
	}

	private static Widget graphic(Widget frame, String name, int size, int x, int y)
	{
		final Widget widget = frame.createChild(-1, WidgetType.GRAPHIC);
		widget.setName(name);
		widget.setOriginalWidth(size);
		widget.setOriginalHeight(size);
		widget.setOriginalX(x);
		widget.setOriginalY(y);
		return widget;
	}
}
