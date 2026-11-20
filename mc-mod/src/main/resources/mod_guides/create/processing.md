---
title: Create: processing machines
sources: https://www.mcmod.cn/item/196535.html, https://www.mcmod.cn/item/227795.html, https://www.mcmod.cn/item/396864.html, https://www.mcmod.cn/item/227757.html, https://www.mcmod.cn/item/196532.html, https://www.mcmod.cn/item/196534.html, https://www.mcmod.cn/item/227804.html, https://www.mcmod.cn/item/468510.html
aliases: Create, 机械动力, Create mod
---
## Mechanical press (动力冲压机)
`create:mechanical_press` is crafted from a shaft on top of andesite casing on top of an iron block. Place it two blocks above a depot, a flat belt or a basin, leaving the block in between empty, and power it through its shaft. Over a depot or belt, or over an item dropped on the ground below, it presses ingots into sheets: iron ingot to `create:iron_sheet`, gold to `create:golden_sheet`, copper to `create:copper_sheet`. Over a basin it compacts, running 2x2 and 3x3 packing recipes. It costs 8 SU per RPM. It does nothing without a valid item below and cannot work on sloped belts.

## Basin and mechanical mixer (工作盆 / 动力搅拌器)
`create:basin` is made from five andesite alloy; `create:mechanical_mixer` from a cogwheel, andesite casing and a `create:whisk`. Put the mixer two blocks above the basin and power it from the side through its cogwheel. Drop or insert ingredients into the basin and the mixer runs mixing recipes, shapeless crafting recipes and potion brewing automatically. Some recipes need heat from a blaze burner under the basin. Pull results out with a funnel or chute on the basin, or click it. The mixer costs 4 SU per RPM.

## Blaze burner (烈焰人燃烧室)
Craft `create:empty_blaze_burner` from iron sheets around netherrack, then right-click a blaze, or use it on a blaze spawner, to get `create:blaze_burner`. Feed it any furnace fuel for normal heat, or `create:blaze_cake` for a period of superheating (the blaze turns blue). Under a basin it heats mixing and compacting recipes that need it; a burner at a higher heat level still runs recipes that need less. Under a fluid tank boiler, normal heat counts as 1 and superheated as 2. Mechanical arms can keep it refuelled.

## Making brass (黄铜锭制作)
Brass is the gateway to Create's mid game. Set up a heated blaze burner, a basin on top, and a mechanical mixer two blocks above the basin. Put in copper ingots and zinc ingots: each copper plus zinc gives two `create:brass_ingot` in the basin. Use a funnel or the mixer's output to collect it. If nothing happens, check that the burner is lit (it needs fuel), that the mixer is spinning, and that the network is not overstressed. Brass goes into brass casing, brass funnels, tunnels, the brass hand and electron-tube machines.

## Encased fan and bulk processing (鼓风机)
`create:encased_fan` is crafted from a shaft, andesite casing and a `create:propeller`. It blows air in one direction or sucks it, depending on rotation, and its reach grows with RPM. When the airflow passes through a block of water it washes items, through lava (or a lit blaze burner) it smelts them, through fire or a campfire it smokes them, and through soul fire it haunts them. Items lying in the stream or riding a belt through it are processed. Washing crushed ores gives nuggets plus a bonus, for example `create:crushed_raw_iron` gives 9 iron nuggets with a chance of redstone.

## Millstone and crushing wheels (石磨 / 粉碎轮)
`create:millstone` (cogwheel, andesite casing, stone) grinds items dropped on top, such as wheat into `create:wheat_flour` or flowers into dyes. `create:crushing_wheel` is made in a mechanical crafter and works in pairs: place two wheels side by side, faces parallel, with exactly one empty block between them and rotating in opposite directions, then drop items into the gap. Raw ore becomes one crushed ore such as `create:crushed_raw_iron`, often with a `create:experience_nugget`. Ore blocks themselves (for example iron ore or zinc ore) give one crushed ore plus a likely second one, which is where the extra metal comes from. Smelt crushed ore into ingots or wash it into nuggets. Wheels cost 8 SU per RPM, and items without a recipe are destroyed.

## Deployer (机械手)
`create:deployer` is crafted from an electron tube, andesite casing and a `create:brass_hand`. It acts like a player: in use mode it right-clicks with the item it holds (placing blocks, applying items to things on a depot or belt), and in punch mode it left-clicks; switch with a wrench. Give it an item by right-clicking it or with a funnel. A redstone signal pauses it. Deployers are the key machine for sequenced assembly, where several deployers along a belt each add a part to an item. It costs 4 SU per RPM.

## Precision mechanism and electron tube (精密构件 / 电子管)
`create:electron_tube` is crafted from `create:polished_rose_quartz` over an iron sheet. Rose quartz `create:rose_quartz` is one nether quartz plus eight redstone, polished by using `create:sand_paper` on it. `create:precision_mechanism` is made by sequenced assembly: put a golden sheet on a belt and pass it through three deployers holding a cogwheel, a large cogwheel and iron nuggets, five loops in total. About 80 percent of results are precision mechanisms; the rest is scrap. It is needed for train controls and other advanced parts.
