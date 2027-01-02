# Don't miss short clicks and key presses

A press that is shorter than a frame or a tick should count like any other.

**Status:** not started. Found on 2027-01-02: right-clicking a file in the file picker shows it in Finder with a firm
two-finger click on a Mac's trackpad, but didn't seem to work at first. Lists miss presses that are too short, and a tap
is the likely case. All of this comes from reading the code; nothing is measured yet.

## Why input gets lost

LWJGL offers input in two ways:

- **State:** `Mouse.isButtonDown` and `Keyboard.isKeyDown` say what was down at the last poll, which is once per frame
  in `Display.update`. A press and release between two polls never shows.
- **Events:** `Mouse.next` and `Keyboard.next` give every press and release in order. The game reads them once per tick,
  so up to 50 ms late.

The rule to aim for: **events for "was pressed", state only for "is held".**

## Where

| Place | What is lost | Reads |
| --- | --- | --- |
| `ScrollableWidget.render` | clicks on entries of every list, and on the scrollbar | state, per frame |
| `Minecraft.checkScreenshot` | F2 | state, per frame |
| `KeyboardInput.setKey` and `tick` | jumping, sneaking and steps, if the key is released within the same tick | events, but keeps only the last state |
| `Minecraft.processInput` | all clicks and scrolling in the world, if the last tick ended over 200 ms ago | events, thrown away |
| Shortcuts such as Ctrl+C in `AC_EditBox.charTyped` | the Ctrl, if it is released before the tick | state of the last poll, not of the event |
| `EventQueue` of the LWJGL3 injector | the newest events, once 256 wait | events |

Not affected: buttons and text fields in menus, and attacking, using and picking blocks in the world. They take events.
Holding the button to repeat those reads the state, which is right.

## Steps

One change each, the first ones matter most.

1. **Measure.** In a temporary build, log how long each press lasts (`Mouse.getEventNanoseconds` of press and release),
   and whether any poll in between saw it. Try taps and firm clicks on a trackpad, and a mouse, with and without a frame
   limit. This shows whether taps are really the cause, and if steps 2 to 4 are worth it.
2. **Lists.** Handle clicks in `ScrollableWidget.onMouseEvent`, which every list already gets for the wheel, with the
   position of the event. Dragging goes on reading the state, but starts from that position.
   - Don't react to both: a frame can see the press before the tick reads its event, so it would click twice.
   - Clicks then come up to a tick later than now, like those of buttons.
   - Best after #218, which changes how screens pass input to their lists.
3. **F2.** Remember the key's event, and take the screenshot after the next frame as now. It has to work in menus and
   without a world too, so check it before `ac$pressFunctionKey` returns for a missing world.
4. **Movement keys.** Remember in `KeyboardInput` which keys were pressed since the last tick, and treat those as down
   for one tick. `releaseAllKeys` has to clear them as well. Scripts can already cancel these keys in
   `LocalPlayer.setKey`, which comes before, so they keep working.
5. **Shortcuts.** Keep the state of Ctrl, Shift and Cmd as of the event that is being read, updated from the events
   themselves, and use it in text fields and `processInput`. Mouse and keyboard have separate queues, so Shift+click
   would also need their times compared. Guess: rare enough to leave.

## Open questions

- **Clicks after a slow frame:** vanilla throws them away after 200 ms too. Guess: so that clicks made during a freeze
  don't hit whatever shows up afterwards, as `setLevel` also sets `lastTickTime` to 0 after loading a world. At
  5 FPS or less it loses every click in the world, though. Comparing the time of each event with the end of loading
  would keep the use and lose less. Keys aren't thrown away.
- **Full queue:** the injector merges mouse motion to at most 2000 events per second, so a 1000 Hz mouse fills the
  queue in a frame of about 0.26 s, and a click after that is dropped. It would log "event queue dropped"; the logs of
  the development runs so far have none. If it happens, drop motion before clicks.

## Leave as they are

- **`keyboard.isKeyDown` of scripts.** Maps depend on it meaning "held now". `keyboard.bindKey` already gets every
  press.
- **Clearing the mouse's queue** when the game grabs or releases the mouse. Otherwise a click could go to both the menu
  and the world.
- **Polling more often,** such as once more per frame. It makes misses rarer without removing them.
