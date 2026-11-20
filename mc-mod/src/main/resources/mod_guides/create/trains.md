---
title: Create: trains
sources: https://www.mcmod.cn/item/608368.html, https://www.mcmod.cn/item/608119.html, https://www.mcmod.cn/item/608120.html, https://www.mcmod.cn/item/608197.html, https://www.mcmod.cn/item/608098.html
aliases: Create, 机械动力, Create mod, Create trains, 机械动力火车
---
## Train track (列车轨道)
`create:track` is made by sequenced assembly, not in a crafting table. Start with a sleeper item (stone slab, smooth stone slab or andesite slab) on a belt, have two deployers add iron or zinc nuggets, then pass it under a mechanical press; the work-in-progress item is `create:incomplete_track`. To lay track, right-click the ground for one piece, or right-click an existing track and then a second point to build a straight run, curve or slope between them. Hold sprint while placing for smoother curves. An S-bend combined with a slope is not allowed. By default straight runs are limited to 32 blocks per placement. Track can pass through a nether portal once the Nether side has been visited.

## Train casing and sturdy sheet (列车机壳 / 坚固板)
`create:railway_casing` is made by using a `create:sturdy_sheet` on a placed brass casing (a mechanical arm can also do this). The sturdy sheet is a sequenced assembly item: crush obsidian into `create:powdered_obsidian`, then on a belt fill it with lava using a spout and press it twice. Train casing is used to craft stations (casing plus compass makes 2 `create:track_station`), signals (casing plus electron tube makes 4 `create:track_signal`) and controls, and it is clicked onto marked track to create bogeys.

## Train station and assembling a train (列车站点)
Right-click a track with `create:track_station`, then place the station next to it. Open the station and press the button to enter assembly mode; marked spots appear on the track. Right-click a marked spot with train casing to make a bogey (`create:small_bogey`); the first bogey becomes the front of the train. Build the train on top and connect it to the bogeys with super glue; one carriage can have at most two bogeys. At least one set of train controls must be part of the train. Press assemble in the station screen. Trains cannot be assembled or disassembled on curved track, and a train must arrive facing the station's direction to stop there.

## Train controls (列车驾驶台)
`create:controls` is crafted from a lever, train casing and a precision mechanism. Attach it to the train before assembling. To drive manually, right-click the controls: W, A, S and D move and steer, the scroll wheel sets the speed limit, and holding sprint sounds a steam whistle if the train has one. The train slows down on curves. Install a second set facing the other way to drive in both directions. For automatic driving, a mob or a blaze burner must sit in front of the controls as conductor, for example on a seat.

## Train schedule (列车时刻表)
`create:schedule` is crafted from a sturdy sheet and paper (4 per craft). Right-click it to add entries such as "travel to station" with wait conditions, like a time delay or the station being redstone-powered; any one fully met condition group lets the train leave. Station names accept the `*` wildcard, and stations sharing a name act as platforms. Enable looping for a repeating route. Right-click the conductor (the seated mob or blaze burner) with the finished schedule to start automatic operation. After driving manually you need to give the schedule again or resume it.
