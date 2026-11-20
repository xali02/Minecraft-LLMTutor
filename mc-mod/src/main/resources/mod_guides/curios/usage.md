---
title: Curios API: accessory slots
sources: https://www.curseforge.com/minecraft/mc-mods/curios, https://docs.illusivesoulworks.com/category/curios, https://docs.illusivesoulworks.com/1.20.x/curios/commands, https://docs.illusivesoulworks.com/1.20.x/curios/slots/preset-slots, https://www.mcmod.cn/class/2029.html
aliases: Curios API, Curios, 饰品栏, accessory slots, baubles, trinkets
---
## Curios accessory slots (饰品栏)
Curios API adds extra equipment slots for accessories such as rings, necklaces and belts. It adds no items of its own. Other mods register the slots and items. Botania's trinkets, for example, go in Curios slots. Press G (the default key, which you can change under Controls) to open the Curios inventory, or use the button in the inventory screen. Only slots that some installed mod or datapack asks for appear. The standard slot types are curio, back (背饰), belt (腰带), body (胸饰), bracelet (手镯), charm (护符), head (头饰), hands (手饰), necklace (项链) and ring (戒指). Items go in a slot only if they are tagged for that slot type. Mending and curses work on items in Curios slots. Mod id `curios`.

## Commands and common problems
Server operators can change slots with `/curios`. `/curios list` shows the slot ids. `/curios set <slot> <player> [amount]`, `/curios add` and `/curios remove` change how many slots of a type a player has. `/curios replace` puts an item in a slot, and `/curios clear` or `/curios drop` empties one slot type or all of them. `/curios reset <player>` restores the default slots and clears equipped curios. Common problems: if an accessory won't go in, the mod that adds it may expect a different slot type. If you see no slots at all, no installed mod has asked for any. Slot settings can also be changed in Curios' config files.
