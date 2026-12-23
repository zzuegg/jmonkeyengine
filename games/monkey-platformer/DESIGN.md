# Jaime and the Lost Lanterns

A complete 3D platformer in the spirit of the classics of the N64 era, built on jMonkeyEngine. All names, places, music and
art are our own. Goal: about 4 hours for the story, 7 to 8 hours to find everything.

## Story

Every year the monkeys of the Lantern Isles light 90 sky lanterns that keep the Hush away, a grey fog that makes everyone too
sleepy to play. On the eve of the festival **Baron Mandrill**, a faded circus star, steals them all to light his own never-ending
show. The lanterns break loose over eight worlds. Jaime sets out to bring them home, freeing his friends on the way.

## How it plays

- **Lanterns** (90) are the main goal. They open new worlds and light up the hub, which visibly wakes up as they return.
- **Mangoes** heal and count: the 100th in a world earns a lantern. **Festival masks** (5 hidden per world) earn another.
- **Moves from the start:** run, jump, double, triple, long jump, backflip, wall jump, ground pound, dive, tail whip, climb, swim.
- **Moves from friends:** tail swing (Pip, world 2), bubble breath (Lulu, 3), banana-leaf glider (Nana Orang, 5), firefly dash (Kiki, 6).
  Older worlds hide a few lanterns that need them.
- **Health** is a mask with 4 parts. At zero, Jaime falls asleep and wakes at the last checkpoint. No lives and no game over.
- **Assist options:** slower game speed, extra health, longer jump forgiveness, camera speed and inversion, color-safe markers.

## Worlds

| # | World | Theme and signature idea | Lanterns | Opens at |
| --- | --- | --- | --- | --- |
| 0 | Lantern Harbor | Hub village in a bay. Its secrets open with every new move | 10 | start |
| 1 | Mango Cove | Tropical island: vines, waterfall, sea ruins with moving platforms | 9 | start |
| 2 | Canopy City | Giant trees, rope bridges, zip lines, rain; learn the tail swing | 9 | 4 |
| - | *Boss: Big Pinch* | Giant coconut crab: bait its charges, pound its cracked shell | 1 | 12 |
| 3 | Sunken Temple | Raise and lower the water to change the paths; diving | 9 | 14 |
| 4 | Ember Caldera | Volcano at dusk: rising lava, crumbling rock, geysers | 9 | 22 |
| - | *Boss: Maestro Howl* | Howler monkey conductor: jump his sound waves to the beat | 1 | 30 |
| 5 | Frostcap Springs | Snow monkeys, hot springs, ice slides and a race down the mountain | 9 | 32 |
| 6 | Clockwork Carnival | Night fairground: giant gears, carousels, hall of mirrors | 9 | 42 |
| 7 | Shifting Dunes | Desert ruins, moving sand, a temple whose rooms rotate | 9 | 52 |
| 8 | Cloud Monastery | Floating islands, wind columns, gliding | 9 | 60 |
| - | *Boss: Baron Mandrill* | Three acts aboard his airship circus | 6 | 68 |

Each world's nine lanterns: seven placed goals (a boss or race, a climb, a puzzle, a secret, a timed run, a friend's request, one
that needs a later move), one for 100 mangoes and one for 5 masks.

## Creatures

| Creature | Behaviour | How to beat it |
| --- | --- | --- |
| Coconut crab | Patrols, rushes when it sees Jaime | Jump on it or whip it; its shell can be thrown |
| Bandit macaque | Steals mangoes and runs away, laughing | Catch it with a dive; it drops double |
| Drum totem | Stone face that stomps down in rhythm | Pound it from above while it rests |
| Toucan bomber | Flies loops and drops gourds that burst | Throw a shell, or bounce off it to reach high places |
| Snapvine | Rooted plant that snaps at nearby feet | Bait it, then whip its stem |
| Howler | Its howl pushes Jaime away in a cone | Go around, or pound to interrupt |
| Puffer | Swims, inflates into a floating platform | Avoid when round; use as a step |
| Ember imp, Frost imp | Hop in groups and leave burning or icy ground | Tail whip clears the group |
| Wind-up acrobat | Clockwork monkey copying Jaime's jumps | Trick it into jumping off |

Friendly: Pip the tamarin (hints, travels along), Nana Orang (shopkeeper), Gogo the gorilla (moves what blocks the way), Kiki the
capuchin (races, and a driver in the kart game), Lulu the proboscis monkey (diver), the snow monkeys.

## Controls

| | Keyboard and mouse | Gamepad |
| --- | --- | --- |
| Move | WASD or arrows | Left stick |
| Camera | Mouse, wheel to zoom, Q to center | Right stick, press to center |
| Jump | Space | A |
| Tail whip, dive when running | Left mouse button or J | X |
| Crouch, pound in the air | Shift or K | Triggers |
| Talk, grab | E | B |
| Pause | Esc | Start |

## Build order

1. Mango Cove to final quality with all base systems, crabs, macaques and totems.
2. Hub, saving, Canopy City and the first boss.
3. The other worlds in parallel, each from the same level contract.
4. Second and third boss, ending, balancing from automated and human play.
