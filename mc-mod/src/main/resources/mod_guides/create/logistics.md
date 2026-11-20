---
title: Create: belts, funnels and item logistics
sources: https://www.mcmod.cn/item/196513.html, https://www.mcmod.cn/item/598059.html, https://www.mcmod.cn/item/396918.html, https://www.mcmod.cn/item/196532.html, https://www.mcmod.cn/item/396921.html, https://www.mcmod.cn/item/396866.html, https://www.mcmod.cn/item/396865.html
aliases: Create, 机械动力, Create mod
---
## Mechanical belt (传送带)
`create:belt_connector` is crafted from six dried kelp. Place two shafts on the same axis, right-click the first with the belt item, then the second; green particles mean the link is valid, red means it is not. A belt can be up to 20 blocks long (15 on a 45 degree slope) and can run flat, diagonal or vertical. Item speed follows the belt's RPM. Right-click a belt with a shaft to add an extra shaft in the middle, and use a wrench to remove one. Belts move mobs and players too. Powering a belt from two sources that spin at different speeds or directions can break things, so drive each belt from one line.

## Depot and weighted ejector (置物台 / 弹射置物台)
`create:depot` is shapeless from andesite alloy and andesite casing. It is a one-block stopped belt: right-click to put an item on it, right-click with an empty hand to take items back, and items dropped on an empty depot are caught. Machines above it work on the held item, so a press two blocks above a depot is the simplest way to make iron sheets by hand. Extra outputs go into its small output buffer. `create:weighted_ejector` is crafted from a golden sheet, a depot and a cogwheel and launches items to a chosen target. Funnels next to a depot or ejector can feed it or pull results off.

## Andesite and brass funnels (安山漏斗 / 黄铜漏斗)
`create:andesite_funnel` (andesite alloy over dried kelp) and `create:brass_funnel` (electron tube, brass ingot, dried kelp) move items between inventories, belts, depots and the ground. Right-clicking a chest with a funnel places it on that chest. A funnel placed normally extracts; place it while sneaking to make it insert, or toggle with a wrench. The andesite funnel pulls one item at a time; the brass funnel can pull whole stacks or a set amount and has a filter slot. A redstone signal locks a funnel. Items lying at the funnel's mouth stop extraction, a frequent cause of jams.

## Chutes and tunnels (溜槽 / 隧道)
`create:chute` (two iron sheets and an iron ingot, 4 per craft) works like a vertical hopper pipe: it takes items from just above and drops them into a container below. An encased fan under a chute blowing upward lifts items up it, and a chute can branch off diagonally from another chute. `create:smart_chute` adds a filter. A chest under a plain chute can still be opened. `create:andesite_tunnel` (two andesite alloy and two dried kelp, 2 per craft) sits on a belt and can split single items off the flow; `create:brass_tunnel` is the brass version. Watch their Ponder scenes for layouts. Goggles show what is inside chutes and tunnels.

## Mechanical arm (动力臂)
`create:mechanical_arm` is crafted from brass sheets, andesite alloy, a precision mechanism and brass casing. Before placing it, hold the arm and right-click targets in range: one click marks an input (blue), two clicks an output (yellow), left-click clears. It then moves items between belts, depots, funnels, basins, blaze burners and other Create blocks within a radius of roughly five blocks. It moves faster at higher RPM. With several targets you can choose round robin, forced round robin or first-target priority. It cannot use vanilla chests or hoppers directly; put a funnel on them. A redstone signal stops it.
