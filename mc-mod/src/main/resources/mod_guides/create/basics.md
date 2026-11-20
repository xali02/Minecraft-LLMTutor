---
title: Create: basics and first materials
sources: https://www.curseforge.com/minecraft/mc-mods/create, https://www.mcmod.cn/class/2021.html, https://www.mcmod.cn/item/227754.html, https://www.mcmod.cn/item/196521.html, https://www.mcmod.cn/item/196522.html, https://www.mcmod.cn/item/227772.html, https://www.mcmod.cn/item/227757.html
aliases: Create, 机械动力, Create mod
---
## Getting started with Create (机械动力入门)
Create has no electricity: machines run on rotation carried through shafts and cogwheels, and every machine draws "stress" from the power sources on its network. Processing happens in the world with animated blocks rather than in GUIs. The mod ships an in-game tutorial system called Ponder (思索): hover over a Create item in your inventory or in JEI and hold the W key to watch a short scene explaining it. A sensible early path is: make andesite alloy, then shafts, cogwheels and andesite casing, build a water wheel or hand crank, then a mechanical press for iron sheets, and work toward brass.

## Andesite alloy (安山合金)
The first and most important Create material, `create:andesite_alloy`. Craft it in a 2x2 grid from 2 andesite and 2 iron nuggets placed diagonally; zinc nuggets work in place of iron nuggets. Once you have a mechanical mixer over a basin, 1 andesite plus 1 iron or zinc nugget also mixes into one alloy without heat. Andesite alloy goes into shafts, the hand crank, basins, funnels, tunnels, sails and andesite casing. Players often run out of iron nuggets early: smelt iron and craft ingots into nuggets, or later wash crushed iron ore with a fan for nuggets.

## Shaft (传动杆)
`create:shaft` carries rotation in a straight line along its axis. Two andesite alloy stacked vertically craft 8 shafts. Every machine needs power from a shaft or cogwheel connected to its input side. You can right-click a shaft with a casing to encase it (the casing item is not used up), and a wrench rotates or un-encases it. Shafts are also needed for belts, which must run between two shafts lying on the same axis. Breaking an encased shaft gives back only the shaft.

## Cogwheel and large cogwheel (齿轮 / 大齿轮)
`create:cogwheel` is crafted shapeless from a shaft and any plank; `create:large_cogwheel` uses a shaft and two planks. Cogwheels pass rotation sideways to neighbouring cogwheels. Two meshed cogwheels of the same size spin at the same speed in opposite directions. A small cogwheel meshed with a large one (placed diagonally, axes parallel) turns twice as fast as the large one, which is the basic way to double or halve RPM. Chaining small and large cogwheels also lets power travel diagonally. Both can be encased with andesite or brass casing.

## Casings (安山机壳 / 黄铜机壳 / 铜机壳)
Casings are made by right-clicking a placed stripped log or stripped wood: with andesite alloy it becomes `create:andesite_casing`, with a brass ingot `create:brass_casing`, with a copper ingot `create:copper_casing`. Andesite casing is the frame for early machines (press, mixer, fan, millstone, drill, saw, gearbox, depot). Brass casing is needed for the mechanical crafter, mechanical arm and train parts; copper casing is used for the spout. A common mistake is trying to craft casing in a crafting table: it is only made by using the material on a block in the world.

## Engineer's goggles and wrench (工程师护目镜 / 扳手)
`create:goggles` are crafted from string, two glass and a golden sheet; worn on the head they show stress capacity, stress impact, item contents of chutes and tunnels, and fluid contents when you look at blocks. `create:wrench` (golden sheets, a cogwheel and a stick) rotates shafts and other Create blocks, switches funnels between extract and insert, and sneak-right-click strips the casing off an encased shaft or cogwheel. Both need `create:golden_sheet`, which only comes from pressing a gold ingot, so build your first mechanical press before you can make them.

## Zinc and brass (锌锭 / 黄铜锭)
Zinc ore `create:zinc_ore` (and `create:deepslate_zinc_ore`) generates underground in the Overworld; mining it gives `create:raw_zinc`, which smelts into `create:zinc_ingot`. Brass `create:brass_ingot` cannot be crafted by hand: put copper ingots and zinc ingots in a basin under a mechanical mixer with a heated blaze burner below the basin; one copper plus one zinc yields two brass. Brass unlocks brass casing, brass funnels and tunnels, the brass hand for deployers, and the flywheel.
