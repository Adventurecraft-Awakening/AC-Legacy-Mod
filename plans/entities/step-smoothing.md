# Keep step smoothing out of the entity's position

Give entities their real height at all times, and apply the smoothing of a step up only when drawing.

**Status:** an idea, not scheduled. #44, which started this, has a small fix instead. Best done together
with other work on the camera or entity rendering. All sizes here are guesses from reading the code;
nothing was built.

## The problem

After a step up, `Entity.move` sets `ySlideOffset` to about the height climbed and lets it fade over a few
ticks. The bounding box is at the right height at once, but the position isn't:

```
y = bb.y0 + heightOffset - ySlideOffset
```

This makes the camera and model rise smoothly. But everything that reads `y` gets the lowered height too:

- **Suffocation (#44):** `isInWall` looked for the head of a short mob in the block it stepped from. It now
  adds `ySlideOffset` back, as vanilla does when saving an entity (`saveWithoutId`).
- **Under water:** `isUnderLiquid` reads the same lowered height. Not known to cause trouble.
- **Scripts:** `entity.getPosition()` dips after each step.

## What would change

- **Position:** about 10 places in `Entity` (`setPos`, `move`, `absMoveTo`, `saveWithoutId`), `LocalPlayer.aiStep`
  and the handlers of `MovePlayerPacket` use `ySlideOffset`. `y` would no longer contain it.
- **Drawing:** about 40 places compute a smooth height from `y` and `yo` or `yOld`, split between vanilla
  and our mixins: the camera, `EntityRenderDispatcher`, `LevelRenderer`, shadows, clouds, particles,
  sound, the map editor and the cutscene camera. There are two ways:

| | Size | Drawback |
|---|---|---|
| Change each place | 250 to 400 lines | A missed place jitters on every step |
| Lower the entities before a frame, and restore them after it | 100 to 150 lines | An error in the middle of a frame must not leave them lowered |

The second needs the offset of the previous tick as well, to interpolate it.

## Sneaking uses the same offset

`LocalPlayer.aiStep` keeps `ySlideOffset` at 0.2 or more while sneaking, which lowers the camera. Without it in `y`:

- **Aiming:** `BucketItem` and `BoatItem` cast their own ray from the player's `y`, outside of rendering. It would
  start 0.2 blocks above the camera, so it can hit another block than the crosshair. Our own items that aim from
  the player need checking.
- **Scripts:** the height of a sneaking player would be 0.2 higher. Decide whether that needs a game rule with
  an old value ([map-behavior-versions.md](../world/map-behavior-versions.md)).
- **Servers:** the client sends its `y` next to the bottom of its bounding box. The difference must stay within what
  servers accept.

## Checks

- Steps from slabs, stairs and soul sand, for the player and for short and tall mobs: smooth to look at, no damage.
- Sneaking: camera height, and buckets, boats and guns hit what the crosshair shows.
- Riding, cutscene cameras, third person and the shadow under a mob during a step.
- Multiplayer: other players climb smoothly, and the server doesn't reject moves.
- A script that logs the player's height on stairs and while sneaking, compared with 0.6.0.
