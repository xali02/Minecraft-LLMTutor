---
title: Botania: generating flowers (making mana)
sources: https://botaniamod.net/faq.html, https://www.mcmod.cn/class/332.html
aliases: Botania, 植物魔法, 植魔, generating flora, 产能花, 产魔力, mana generation
---
## How generating flowers work (产能花)
Generating flowers turn a resource into mana. Each one has a small internal buffer and sends its mana to one Mana Spreader. When you place one, it links to the nearest spreader, or to the next spreader you place if none is in range. Use the Wand of the Forest in Bind Mode to link it to a different spreader. Point the spreader at a Mana Pool. A typical starter setup is a pool, a spreader pointed at it, and a few flowers around the spreader. Generating flowers cannot fill a pool directly; the mana has to go through a spreader. Flowers that are harder to automate usually produce more mana, so upgrade once your first setup works.

## Endoflame (火红莲)
The Endoflame (`botania:endoflame`) is the usual first generator. Apothecary recipe: 2 brown petals, 1 red petal and 1 light gray petal, plus seeds. It picks up burnable items dropped near it, one at a time, and turns them into a small amount of mana. Each item burns for about half as long as in a furnace. It will not burn fuels that leave something behind, such as lava buckets. It also wastes part of any single item whose burn time is longer than about two coal blocks. Coal, charcoal and logs are good fuel. To automate it, feed items from a hopper or chest into an Open Crate (`botania:open_crate`) above the flowers, and use a timer so they do not take everything at once.

## Hydroangeas (水绣球)
Hydroangeas (`botania:hydroangeas`) take in still water sources around them (a 3x3 area at their own height) and turn them into mana. Apothecary recipe: 2 blue petals and 2 cyan petals, plus seeds. They need no fuel, and they work faster in rain, but their output is low. They also decay after about three in-game days and turn into a dead bush. This is intended, not a bug. Use them only to get started. If the pool level seems not to move with Hydroangeas, that is normal for passive flowers. Switch to Endoflames or better generators.

## Thermalily (炽玫瑰)
The Thermalily (`botania:thermalily`) is the lava counterpart of the Hydroangeas, with very high output while it is active. Apothecary recipe: 1 red petal, 2 orange petals, a Rune of Earth and a Rune of Fire. After it absorbs one lava source at its own height, it makes mana for about 30 seconds. It then has a random cooldown of 20 seconds to 5 minutes. A comparator shows the cooldown, at 20 seconds per signal level. Lava that touches it during the cooldown is eaten and resets the cooldown, so time your dispensers carefully. It counts as semi-automatable, because collecting lava automatically is not possible.

## Munchdew, Gourmaryllis and Kekimurus (咀叶花 / 彼方兰 / 贪食花)
The Munchdew (`botania:munchdew`) eats leaves near it and makes a lot of mana per tree, but drops no saplings. After clearing its area, it rests for about a minute. Recipe: lime, red and green petals plus a Rune of Gluttony. The Gourmaryllis (`botania:gourmaryllis`) eats dropped food. It digests one item at a time, and bigger foods give more mana. It loves variety and does poorly when fed the same food over and over. Its recipe uses light gray, yellow and red petals, a Rune of Fire and a Rune of Summer. The Kekimurus (`botania:kekimurus`) eats placed cakes. Its recipe uses white, orange and brown petals, a Rune of Gluttony and pixie dust, so it comes after Alfheim.

## Entropinnyum, Narslimmus, Spectrolus, Rosa Arcana (热爆花 / 粘球草 / 斑斓花 / 阿卡纳蔷薇)
The Entropinnyum (`botania:entropinnyum`) absorbs TNT that explodes near it on dry land, cancels the damage and gives a large burst of mana. It only absorbs when its buffer is empty, and duplicated TNT is far less efficient. The Narslimmus (`botania:narslimmus`) collects mana from slimes that spawn naturally in slime chunks; bigger slimes give more. The Spectrolus (`botania:spectrolus`) eats dropped wool in a set color order starting from white, so the wand shows which color it wants next. The Rosa Arcana (`botania:rosa_arcana`) turns XP from nearby players, XP orbs and enchanted items into mana. Its recipe uses pink, purple and lime petals plus a Rune of Mana.

## Dandelifeon and Rafflowsia (启命英 / 噬草花)
The Dandelifeon (`botania:dandelifeon`) is probably the most efficient generator, and also the hardest to use. While it gets a redstone signal, it runs Conway's Game of Life on a 25x25 area of Cellular Blocks centered on itself, stepping twice per second. Cells that reach the 3x3 center are absorbed for mana, and older cells give more. Absorbing any cell kills the rest of the board. Cellular blocks are made from cactus, carrots, potatoes and beetroots, and they break easily. The Rafflowsia (`botania:rafflowsia`) eats other special flowers placed near it. Feeding it many different kinds gives huge amounts of mana, while repeating the same kind gives less each time.
