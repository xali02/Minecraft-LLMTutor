---
title: AppleSkin: reading hunger and saturation
sources: https://www.curseforge.com/minecraft/mc-mods/appleskin, https://www.mcmod.cn/class/744.html
aliases: AppleSkin, 苹果皮, AS
---
## What AppleSkin shows
AppleSkin adds no items, blocks or game mechanics; it only displays food information the game normally hides. Food item tooltips show how much hunger and saturation each food restores. While you hold food, the hunger bar previews how much it would refill, and the health bar previews the health it is expected to give back. The HUD also shows your current saturation and exhaustion, and the F3 debug screen gains hunger, saturation and exhaustion values. Use the tooltips to compare foods: high-saturation meals keep you full much longer than snacks with the same hunger value.

## Saturation and exhaustion
Saturation is a hidden buffer on top of the hunger bar: while you have saturation, it drains before the visible hunger points do. Exhaustion builds up from actions such as sprinting, jumping and fighting, and each time it fills it eats into saturation first, then hunger. AppleSkin makes both visible so you can tell when to eat. AppleSkin is mainly a client mod, but it should also be installed on the server for the saturation and exhaustion values to be accurate, since the server sends them to the client.
