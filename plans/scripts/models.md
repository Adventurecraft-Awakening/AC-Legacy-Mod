# Script models, and models from Blockbench

What `Model` and `ModelBlockbench` are for, how a Blockbench model maps to them, and what is left.

**Status:** `Model.add` (#208), `ModelBlockbench.addCube` (#209) and `removeAll` (#213) are done. Three real `.bbmodel` files were converted to
scripts and looked at in the game (2027-01-01): with up to 46 bones, 6 deep, and textures up to 256x256. Each corner is where the file has it, and
has the right place in the texture.

## Moving a model in the world

The position and rotation of a `ModelBlockbench` are the values from Blockbench. A script that sets them to move the
model overwrites its shape. That is what #152 is about, with new methods such as `setWorldPosition`.

An empty `Model` already does this: it draws nothing, and its transform is the same as the one #152 adds. The parts have it as
their `modelAttachment`, which `root.add(part)` sets. Then `root.moveTo` and `root.rotateTo` move all parts at once.

- **Why not #152 as it is** (it is safe for existing scripts, as models without a world transform are drawn the same):
  - Its "world" position is relative to what the model is attached to.
  - It isn't interpolated, so a model that moves each tick would step.
  - Each part of a model needs its own call; a root needs one.
- **No `moveWorldPosition`** (User, 2027-01-01): it only adds to three fields, as `root.x += dx` does. `moveBy` moves along the axes of
  the model.
- **Ruled out: a class `ModelRoot`.** It did nothing that an empty `Model` can't (User, 2027-01-01).
- **Only `Model` has `add`** (User). Bones in bones take `modelAttachment`.
- **Ruled out: one matrix instead of the fields.** Scripts of maps read and write `x`, `yaw` and so on, a matrix doesn't keep
  the angles that `rotateBy` adds to, and interpolating matrices shrinks the model on the way.
- `add` clears `attachedTo` of the model, as that wins over `modelAttachment` without a message. To follow an entity, set it on
  the root.
- A root must stay in rendering, or its previous position isn't updated. `removeFromRendering` of a root doesn't hide
  its models, `removeAll` removes them too.
- **Light:** with `colorMode` 3, a model copies the color of its root, which is white unless a script sets it. With 1, it has the
  light of its own `attachedTo`, which `add` clears, so its color then stays as it was.

## From Blockbench

| Blockbench | Script |
|---|---|
| Cube: `from`, `to`, `uv_offset`, `inflate`, `mirror_uv` | `addCube` |
| Group, which is a bone: `origin`, `rotation` | A `ModelBlockbench` with `setPivot` and `setRotation`, and position 0 |
| Cube with a rotation of its own | The same, with only that cube |
| Group in a group | `modelAttachment` |
| Place in the world | An empty `Model`, with `add` |

- **Rotation is `[x, y, z]` as it is,** so "yaw" is around X here. In `Model` it is around Y.
- **Checked against the source of Blockbench:** corners of random models, with cubes in two nested bones, are within 0.00005
  blocks (the code wasn't kept, but a second check in a review agreed). The texture of each face is checked in `ScriptModelBlockbenchTest`.
- **`addCube` beside `addBox`:** `addBox` takes whole sizes, and a second one moves the first, as the size is part of the
  transform. It stays as it is, since accepting fractions would change models that pass them today.
  Don't mix the two in a model.
- **The file leaves out defaults:** `uv_offset`, `inflate` and `mirror_uv` are only there if set.
- **Not covered:** `stretch` of a cube. Projects for "Modded Entity" also don't round sizes down for the texture, so a cube with a
  fraction gets another layout there.
- **Light:** by default, a model has the light at its zero point, which is a corner of the box with `addBox`. For a bone that is the
  origin of the whole model, usually exactly at the floor: an arm with its pivot at (5, 22, 0) read the block below
  from a roll of 5 degrees on, and had 5% brightness in the game. So all models read the light a quarter of a block higher (User, 2027-01-01).
  - Measured with turned bones on a full block and on soul sand: that is enough for pivots like those of a player, and for (8, 16). A
    bone with its pivot at (16, 16) still reaches the ground in 45 of 481 rotations, instead of 141. Not enough on a slab, but the
    game lights slabs from the blocks around them.
  - It also applies to models of old maps: those in the top quarter of a block now have the light of the block above.
  - **Ruled out (User): storing a point for each model,** the average center of its cubes. The pivot would also do, but needs a flag
    for models with `addCube`, so that the others keep their light.
  - The position was rounded to the nearest block at first, and is rounded down since 0.6.0. Vanilla's mobs use 66% of their height.
- **Groups of Blockbench only work with `addCube`.** A parent with `addBox` moves its children by the size of its box.

## Animations of Blockbench

They add to the values of a bone, per keyframe (`displayRotation` and `displayPosition` in its `timeline_animators`).

- **Rotation fits:** `rotateTo` with the rotation of the bone plus that of the animation. It is interpolated between ticks.
- **Position doesn't, for bones that are rotated.** Blockbench moves the bone with its pivot, along the axes of its parent.
  `moveTo` on a bone moves only what is in it, along its own rotated axes, and X and Z the other way.
- **Scale** works but isn't interpolated: `prevScaleX` and the others are kept, and never read by `transform`.

## Left

- **#152 is closed** (User, 2027-01-02), with an example of `Model.add` as the reply. Still open: whether that covers its author's case, and
  how they export models today.
- **The light of bent models:** the head of a hunched werewolf is nearly black on flat ground, as the light of its bones is read just below the
  floor, even a quarter of a block higher. Reading the light once at the root, for all of its models, would fix it. Not decided (User, 2027-01-01).
- **A converter:** `scripts/bbmodel_to_script.py` on the local branch `exp/bbmodel-to-script` turns a `.bbmodel` with box UV into a script and its
  texture. Not in `main`.
- **An exporter,** best as a small Blockbench plugin that writes these calls. The Java export of Blockbench doesn't fit: it has
  coordinates relative to the bone, can flip Y and uses radians.
- **A texture per face** instead of box UV: six areas for each cube, with fractions, rotation and missing faces. Guess: 60
  lines. Wait until a model needs it.
- `pixelSize` of `ModelBlockbench` can become a constant, as #152 does. Scripts can't see it.
- Light the whole model from the root, as vanilla's mobs have one brightness. Each part now has its own, so they can differ.
