---
title: Waystones: teleporting between waystones
sources: https://www.curseforge.com/minecraft/mc-mods/waystones, https://www.mcmod.cn/class/1339.html, https://mods.twelveiterations.com/mc/waystones, https://mods.twelveiterations.com/mc/waystones/waystone, https://mods.twelveiterations.com/mc/waystones/warp-stone, https://mods.twelveiterations.com/mc/waystones/return-scroll, https://mods.twelveiterations.com/mc/waystones/unbound-scroll, https://mods.twelveiterations.com/mc/waystones/sharestone, https://mods.twelveiterations.com/mc/waystones/portstone, https://mods.twelveiterations.com/mc/waystones/warp-plate
aliases: Waystones, 传送石碑, 指路石
---
## Waystone (传送石碑)
`waystones:waystone` is a block you activate and can later teleport back to. Right-click it once to activate it for yourself; right-click an activated waystone to open a list of your other activated waystones and travel to one. Sneak-right-click to rename it. Waystones generate in villages (configurable) and can also be crafted: stone bricks around a warp stone with obsidian along the bottom. Variants exist as `waystones:mossy_waystone`, `waystones:sandy_waystone`, `waystones:blackstone_waystone`, `waystones:deepslate_waystone` and `waystones:end_stone_waystone`. Teleporting costs experience levels based on distance, with a separate cost for crossing dimensions; server owners can change or disable this.

## Warp stone (传送石)
`waystones:warp_stone` is a reusable teleport item crafted from amethyst shards, ender pearls and an emerald in the centre. Hold right-click to charge it, then pick any waystone you have activated. It is not consumed, but it has a cooldown that belongs to the player rather than the item, so carrying several warp stones does not help. It is also an ingredient for waystones, sharestones and portstones, so make one before trying to craft those.

## Scrolls (传送卷轴 / 返回卷轴 / 绑定卷轴)
Scrolls are single-use teleports, each crafted 3 at a time from paper, gold nuggets and purple dye (warp and bound scrolls also need an ender pearl; return scrolls do not). Hold right-click to use one. `waystones:return_scroll` takes you to your nearest activated waystone. `waystones:warp_scroll` opens the list and lets you pick any activated waystone. `waystones:bound_scroll` is used on a waystone first to bind it to that spot, and afterwards teleports you there. Scrolls are the cheap option early on before you can afford a warp stone.

## Sharestone and portstone (共享石碑 / 单向传送石碑)
`waystones:sharestone` works for every player without activation: right-click it to jump to any other sharestone of the same colour. Craft it from stone bricks, a warp stone and obsidian, then craft it with a dye to colour it (bone meal clears the colour); each colour (for example `waystones:red_sharestone`) is its own network, which makes them good for shared server hubs. `waystones:portstone` (stone bricks, a warp stone and polished andesite) is a one-way waystone: it opens the waystone list so you can leave from it, but nobody can teleport to it.

## Warp plate and attuned shard (传送石板 / 共鸣碎片)
`waystones:warp_plate` is crafted from stone bricks, `waystones:warp_dust` (ender pearl plus amethyst shard, 4 per craft) and flint. When placed it produces a `waystones:attuned_shard` linked to it. Carry that shard to a second warp plate and insert it: standing on the second plate for a moment then teleports you to the first one. A plate can hold several shards. Warp plates also move mobs and items that stand on them.

## Inventory button and settings
Waystones can add a teleport button to the inventory screen. Depending on the server config it is off, returns you to the nearest waystone, opens the full waystone list, or targets one named waystone; it has its own cooldown. Other config options control the XP cost per distance, the dimension-travel cost, warp stone cooldown and charge time, whether waystones spawn in villages and in the wild, and whether generated waystones are unbreakable. If teleporting fails with "Not enough experience", you need more XP levels for that distance.
