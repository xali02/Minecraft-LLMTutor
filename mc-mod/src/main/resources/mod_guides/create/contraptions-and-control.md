---
title: Create: contraptions, redstone and control blocks
sources: https://www.curseforge.com/minecraft/mc-mods/create, https://www.mcmod.cn/class/2021.html, https://wiki.createmod.net/users
aliases: Create, 机械动力, Create mod
---
## Mechanical bearing, sails and windmills (动力轴承 / 风帆)
`create:mechanical_bearing` (a wooden slab, andesite casing and a shaft) turns the blocks glued to its face. `create:white_sail` is crafted from wool, sticks and andesite alloy (2 per craft); a sail frame is the same without cloth. Attach sails to a windmill bearing and right-click it to assemble a windmill that turns on its own; more sails give more stress capacity.

## Clockwork bearing (时钟轴承)
`create:clockwork_bearing` is crafted from a wooden slab, brass casing and an electron tube. With rotation it turns the structure on its face like the hand of a clock, following the time of day; a second structure in front of the first becomes the minute hand.

## Rope pulley (绳索滑轮)
`create:rope_pulley` is crafted from andesite casing, wool and an iron sheet. Right-click it to assemble the blocks below it and turn its input to lower or raise them on a rope, like an elevator. It is the simplest way to move a platform straight down or up.

## Contraption tools: harvester, saw, drill and plough (收割机 / 动力锯)
`create:mechanical_harvester` (andesite alloy, an iron sheet and andesite casing) harvests grown crops it passes on a moving contraption and replants them. `create:mechanical_saw` (iron sheet, iron ingot and andesite casing) cuts trees on a contraption and processes logs into planks on a belt when placed upright. Drills mine blocks and ploughs break soft blocks on a moving contraption; glue them to a minecart, piston or bearing contraption with super glue.

## Portable storage interface (移动式存储接口)
`create:portable_storage_interface` is crafted from andesite casing and a chute. One on a moving contraption and one fixed in the world swap items with the contraption's storage when they pass face to face, so a harvester cart can unload into chests on the way. A redstone signal stops a stationary interface.

## Contraption controls and mechanical roller (装置控制器 / 动力压路机)
`create:contraption_controls` (a button, andesite casing and an electron tube) is placed on a contraption; right-click it to turn the tools of the contraption on or off, or set a filter to switch only one kind. `create:mechanical_roller` (an electron tube, andesite casing and a crushing wheel) on a contraption flattens the ground it passes and can pave it with blocks from the contraption's storage, which is how track or road builders work.

## Linked controller and redstone link (遥控器 / 无线红石信号终端)
`create:redstone_link` (a transmitter on andesite casing, 2 per craft) sends redstone wirelessly to every link with the same two frequency items. `create:linked_controller` (a wooden button and a redstone link) is a handheld remote: bind its buttons to frequencies, then hold it and press keys to send signals, for example to drive a contraption by hand.

## Cuckoo clock (布谷鸟钟)
`create:cuckoo_clock` is crafted from planks, andesite casing and a clock. Powered by rotation it shows the time of day, and at noon and at night its bird comes out; a comparator reads the time from it.

## Display link and display board (显示链接器 / 翻牌显示器)
`create:display_link` (a transmitter on brass casing) reads information from the block it is attached to, such as the item count of a chest, a stressometer, a train station's next arrivals or the time, and writes it to a target: a sign, a lectern, a nixie tube or a `create:display_board`. Right-click the source first, then place the link on the target. Display boards (andesite alloy and an electron tube, 2 per craft) join into big screens and need rotation to flip their letters.

## Rotation speed controller (转速控制器)
`create:rotation_speed_controller` is crafted from a precision mechanism and brass casing. Fed by a shaft, it drives a large cogwheel placed on top at the speed you set, faster or slower than its input, up to 256 RPM. Use it to run a machine at a fixed speed, such as fans or crushing wheels at full speed.

## Sequenced and adjustable chain gearshifts (可编程齿轮箱 / 可调节链式传动箱)
`create:sequenced_gearshift` (brass casing, a cogwheel and an electron tube) turns its output a set angle, distance or time, in steps you program, each time it gets a redstone pulse: the way to move a gantry or bearing an exact amount. `create:adjustable_chain_gearshift` (an encased chain drive and an electron tube) changes the speed it passes on according to the strength of a redstone signal.

## Smart observer and threshold switch (智能侦测器 / 存量转换器)
`create:content_observer` (an electron tube, brass casing and an observer) emits redstone when the inventory, belt, chute or pipe in front of it holds items matching its filter. `create:stockpile_switch` (an electron tube, brass casing and a comparator) watches how full the inventory it faces is and turns its signal on above an upper share and off below a lower one, for example to stop a farm when its chest is full.

## Item vault (保险库)
`create:item_vault` is crafted from an iron sheet and a wooden barrel. Placed next to each other, vaults join into one big multi-block storage (up to 3 blocks wide), much larger than chests. They cannot be opened by hand: funnels, chutes and mechanical arms put items in and take them out.

## Valve handles (阀门手轮)
`create:copper_valve_handle` is crafted from a copper sheet and andesite alloy; dye it for other colours. Placed on a shaft or gearbox, it turns the shaft when you right-click it, a set angle per click: a hand crank for precise moves of bearings and gantries rather than for steady power.

## Schematicannon and schematic table (蓝图加农炮 / 蓝图桌)
`create:schematic_table` (wooden slabs and smooth stone) writes schematic files from the schematics folder onto empty schematics. `create:schematicannon` (an iron block, logs, smooth stone and a dispenser) then builds the schematic in the world, block by block, from chests placed next to it and gunpowder as fuel. Use a schematic and quill to save your own builds.

## Clipboard (剪贴板)
`create:clipboard` is crafted from andesite alloy, paper and planks. It holds a checklist you can write and tick off, and it copies the settings of a Create block (filters, frequencies, schedules) onto other blocks: right-click the first to copy, then the others to paste.

## Train signal (列车信号机)
`create:track_signal` (railway casing and an electron tube, 4 per craft) is placed next to a track and splits the network into sections; a train only enters a section when no other train is in it. Use signals where lines cross or share a track so trains wait instead of colliding.
