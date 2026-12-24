# Canopy Kart

A racing game for the monkeys of the Lantern Isles, who also star in "Jaime and the Lost Lanterns". Every year after the lantern
festival they race for the Golden Mango, and every year Baron Mandrill has a plan for it. All names, places, music and art are our
own.

The rule for every feature: it must change what the player decides, not only how the screen looks.

## The lantern on every kart

A paper lantern hangs from the back of each kart. It fills when the driver does something well or bold:

| Source | Share of the lantern |
| --- | --- |
| Drift boost, by level | 15, 30, 45 % |
| Mango picked up from the road | 9 % |
| Passing close by a hazard or a kart at speed | 12 % |
| Landing a jump with a boost | 12 % |
| Item box | 6 % |
| Being hit | 30 % |

A full lantern glows, which rivals can see too, and gives one use of the driver's own ability. So skill earns abilities, while luck
gives items. The two are on separate buttons.

## Drivers and abilities

The abilities are the same as in the platformer, seen from the driver's seat.

| Driver | Ability | In a race | The trade-off |
| --- | --- | --- | --- |
| Jaime | Lantern Wings | 3.5 s of flight above peels, hazards and gaps, and over the shoulder without slowing | Steers wide, and a landing off the road costs time |
| Gogo | Chest Drum | A shockwave pushes away karts and clears coconuts, peels and hazards within 14 m | Helps only in a crowd |
| Pip | Acorn Copter | 4 s of hovering at knee height: grass, sand, water and ice do not matter | No drifting while hovering |
| Nana Orang | Quick Fix | Puts a boost ramp on the road that stays for 15 s | Rivals can use it as well, but for them it gives half |
| Kiki | Tail Hook | Hooks the kart ahead, up to 40 m away, and slings past it | Needs somebody in front |
| Lulu | Nose Balloon | 4 s of being big and bouncy: throws back whatever hits, and floats over drops | Slower in bends |
| Dash | Stripe Rush | 3 s of sprint that can also run along the barriers | Everyone behind gets the slipstream |
| Baron Mandrill | Hat Trick | Trades places with the kart ahead, up to 36 m away | Also trades speed and direction |
| Bandit | Snatch | Takes the item of the nearest kart within 20 m | Useless when nobody holds one |

## Items

The basic set is banana peel, coconut, chili, leaf shield, parrot and thunder drum. The items of our own:

- **Ticking parcel.** *Done.* A parrot flies a parcel to the leader. Whoever has it passes it on by touching another kart. After 12
  seconds it bursts and hits everyone within 6 m, so its holder wants company and the others want distance. There is only one at a time.
- **Echo mask.** *Done.* A solid copy of the kart drives the line of its last 6 seconds backwards, towards everyone who follows. Taking
  another line than the kart in front is safe.
- **Sticky gum.** *Done.* Ties the kart to the one ahead for 5 seconds, or to the one behind if nobody is ahead. It pulls the one behind and
  holds the one in front, and both share every boost and every spin.
- **Rhino charge.** *Done.* For the last places: the kart becomes a rhino that pushes everyone aside.

An item that would do nothing at the moment, such as gum with nobody near, stays with the kart.

## Tracks

Each track has one idea that no other track uses, and it changes the race from lap to lap.

| # | Track | Its idea |
| --- | --- | --- |
| 1 | Lagoon Loop | **Tide.** The sea falls every lap. On lap 2 a sandbar appears, on lap 3 a road through a sunken ruin |
| 2 | Drum Temple | **Beat.** Tiles, totems and boost pads move with the music, which gets faster on the last lap  *Done* |
| 3 | Canopy Switchyard | **Points.** Gongs hang over the forks. Driving through one switches the bridge for everybody behind  *Done* |
| 4 | Clockwork Carnival | **Turning ground.** The road crosses a carousel and the teeth of a giant gear, and it turns the other way every lap. Pendulums swing on the way around the gears  *Done* |
| 5 | Frostcap Run | **Tracks in snow.** Karts press ruts that are fast to follow, until too many turn them into ice. Snowballs grow until they block the road, unless somebody pushes them on. From lap 2 a way leads over the frozen lake  *Done* |
| 6 | Ember Caldera | **Rising lava.** With each lap it floods another low stretch of road. Karts hop through it slowly, climb a ledge around it, or hit one of three geysers that take turns with the beat. On the last lap a great geyser throws karts across the lake. The volcano drops rocks into rings on the road  *Done* |
| 7 | Cloud Monastery | **Wind.** It turns every 16 beats, and bells ring four beats before. Karts are fast with it and slow against it on two open ridge roads beside the sheltered courtyards. The east wind brings a short cut of clouds into the pass, the west wind takes it away. It carries sky lanterns across the road, whose light fills a kart's own lantern. On the last lap it is a storm  *Done* |
| 8 | Baron's Big Top | **Cheating.** The Baron changes one rule with every lap of a kart, shown by a card that also comes before the line: no brakes, then the whole picture mirrored with map and steering, then low gravity. Trampolines throw karts through burning hoops, which give a boost, and the high ones are only reached in the light lap. A ring road leads around the giant Baron, and on the last lap a road over trampolines opens. In a heist every point changes the rule for all  *Done* |

Tracks 1 to 4 are the Mango Cup, 5 to 8 the Mandrill Cup.

Creatures from the platformer live on the tracks, and each asks for a decision:

- **Coconut crabs** cross the road sideways and stop at odd moments. A hit spins the kart out, but passing closely fills the lantern.
- **Snapvines** guard the inside of bends. They bite where a kart is going to be, so braking or swerving makes them miss. They eat
  the item of their victim, and are harmless for a moment after each bite, which helps whoever follows.
- **A toucan** flies ahead of the first kart in its part of the track and drops gourds. A ring on the road shows where.
- Drum totems hop across the road in rhythm (Drum Temple). Karts can pass below them. *Done.*
- Bandit macaques steal mangoes from anyone who drives past slowly. *Planned.*

Shockwaves, coconuts, charging and ballooning karts knock them away.

## Modes

- **Cup:** four races with points against seven rivals, on three levels of difficulty. The rivals stay the same. Places give 10, 8, 6, 5, 4, 3, 2 and 1
  points, the last race decides between equal points, and the rival with the fewest points starts in front. *Done for both cups.*
- **Time trial:** against the clock and the ghost of the best run.
- **Mango Heist:** one golden mango, two teams of four. It appears 110 m in front of most karts, and whoever is left behind drives faster. The carrier is slower and cannot use items or the ability, but can throw
  the mango to a partner. Rivals steal it by touching the carrier, and a hit makes the carrier drop it. Bringing it over the
  line gives a point, three points win, and after four minutes the team that leads. *Done, also online.*
- **Online:** a quick match without any choices besides the driver and a wish for the kind of race, and lobbies for friends. There is one
  meeting place for all wishes, which take turns, because three would leave players alone more often. *Done.*
- **Meddler:** twice in each lap the last driver, or the last player who is no computer, picks how the race changes for everyone, from three of seven cards. The card
  counts until the next one is played. *Done, also online: the light depends on the step of the race, so the host plays the card that the guest saw.*
- **Split screen** for two to four players in every mode.

## Build order

1. First track, karts, basic items. *Done.*
2. The cast at the wheel, the lantern and all nine abilities, with computer drivers that use them.
3. Tide and creatures on Lagoon Loop. Menus, driver choice, time trial.
4. Drum Temple, Canopy Switchyard and Clockwork Carnival, then the Mango Cup.
5. The new items, Mango Heist and split screen.
6. The Mandrill Cup and Meddler.
