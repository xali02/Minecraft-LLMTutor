---
title: Create: progression tutorial
sources: https://www.curseforge.com/minecraft/mc-mods/create, https://wiki.createmod.net/users, https://www.mcmod.cn/class/2021.html
aliases: Create, 机械动力, Create mod, tutorial, progression
---
## First materials
Create runs on rotation, not electricity: a power source turns shafts and cogwheels, and every machine on the network draws stress from it. Everything early is built from andesite alloy and andesite casing. Hold W over any Create item to watch its Ponder scene.

- `create:andesite_alloy`: The base of every early machine. Craft 2 andesite and 2 iron (or zinc) nuggets diagonally in a 2x2 grid.
- `create:shaft`: Carries rotation in a straight line. Two andesite alloy stacked vertically make shafts.
- `create:cogwheel`: Passes rotation sideways to the next cogwheel; a large cogwheel next to a small one changes speed.
- `create:large_cogwheel`: Doubles or halves the speed against a small cogwheel, and turns the axis by 90 degrees.
- `create:andesite_casing`: The frame of the first machines. Right-click a placed stripped log or stripped wood with andesite alloy.

## Rotational power
Machines need a power source. A hand crank is enough to test, a water wheel or windmill runs a small workshop. Watch the stress: too many machines on one source stop the whole network.

- `create:hand_crank`: Right-click to turn it; it gives a little power and makes you hungry.
- `create:water_wheel`: Eight planks around a shaft. Flowing water over or beside it turns it all the time.
- `create:windmill_bearing`: Glue sails to its face and right-click it to start a windmill; more sails give more stress capacity.
- `create:white_sail`: The sail blocks of a windmill.
- `create:gearbox`: Sends rotation out of all four sides around its axis.
- `create:clutch`: Cuts the rotation while it gets a redstone signal.
- `create:gearshift`: Reverses the rotation while it gets a redstone signal.
- `create:speedometer`: Shows the speed (RPM) of the shaft through it.
- `create:stressometer`: Shows how much of the network's stress capacity is used.

## Pressing and sheets
The mechanical press is the first processing machine: over a depot, belt or an item on the ground it presses ingots into sheets, which most later machines need.

- `create:mechanical_press`: Built from a shaft, andesite casing and an iron block. Place it two blocks above where items wait and power it.
- `create:depot`: A one-item stopped belt to put under the press; right-click to place or take items.
- `create:iron_sheet`: Pressed from iron ingots. Needed for chutes, the mechanical saw, harvester, rope pulley and electron tubes.
- `create:copper_sheet`: Pressed from copper ingots. Needed for fluid pipes, the hose pulley and copper valve handles.
- `create:golden_sheet`: Pressed from gold ingots. Needed for goggles, the wrench, the weighted ejector and the steam engine.
- `create:goggles`: Engineer's goggles show stress, speed and the contents of machines when you look at them.
- `create:wrench`: Rotates blocks and picks Create blocks up again with sneak-right-click.
- `create:copper_valve_handle`: A copper sheet and andesite alloy. Turns a shaft a set angle per click, for exact moves of bearings and gantries.

## Belts and item transport
Belts, funnels and chutes move items between machines, so a press or a saw can work on its own.

- `create:belt_connector`: Six dried kelp. Right-click two shafts on the same axis to connect them with a belt up to 20 blocks long.
- `create:andesite_funnel`: Puts items into or takes them out of chests, belts and depots, one at a time.
- `create:andesite_tunnel`: Sits on a belt and splits items off the flow.
- `create:chute`: Two iron sheets and an iron ingot. A vertical pipe for items; a fan under it blows items up.
- `create:weighted_ejector`: A golden sheet, a depot and a cogwheel. Throws items or players to a target you set.
- `create:item_vault`: An iron sheet and a barrel. Vaults join into one big storage that funnels and arms fill.

## Mixing, heat and brass
A mechanical mixer over a basin makes alloys and mixtures; a blaze burner under the basin heats it. Brass, made here from copper and zinc, unlocks the advanced machines.

- `create:basin`: The pot that mixers and presses work in. Put ingredients in by hand or with funnels.
- `create:mechanical_mixer`: Place it two blocks above a basin and power it to mix the basin's contents.
- `create:empty_blaze_burner`: Iron sheets around netherrack. Right-click a blaze (or a spawner) with it to catch one.
- `create:blaze_burner`: Heats the basin above it while it burns fuel; most alloys need heat.
- `create:zinc_ingot`: Mine zinc ore and smelt raw zinc. With copper it makes brass.
- `create:brass_ingot`: Mix copper and zinc in a heated basin.
- `create:brass_casing`: Brass on stripped wood. The frame of the mechanical arm, crafter and other advanced machines.

## Processing machines
Bulk processing machines crush, mill, cut, wash and smelt many items at once, which also doubles ore output.

- `create:encased_fan`: Blows items through the air; through water it washes, through lava it smelts, through soul fire it haunts.
- `create:millstone`: Grinds items dropped on top, such as wheat into flour.
- `create:crushing_wheel`: Two of them turning toward each other crush ores into crushed ore with extra output.
- `create:mechanical_saw`: Cuts trees on a contraption, or turns logs into planks on a belt when placed upright.
- `create:mechanical_drill`: Mines the block in front of it, alone or on a moving contraption.

## Fluids
Fluid pipes and pumps move water, lava, honey and chocolate. Spouts fill items, item drains empty them.

- `create:fluid_pipe`: A copper sheet and copper ingots. Pipes connect on their own; a wrench closes a side.
- `create:mechanical_pump`: A cogwheel on a pipe. Pushes fluid the way its arrow points while it turns.
- `create:fluid_tank`: Stores fluid; tanks stack into big tanks, and boilers are built from them.
- `create:spout`: Fills bottles and other items below it from its tank.
- `create:item_drain`: Empties buckets and bottles dropped on it into its tank.
- `create:hose_pulley`: Drains or fills a body of fluid below it; a big pool counts as infinite.

## Precision and brass machines
Rose quartz gives the electron tube, and sequenced assembly gives the precision mechanism; together with brass they build the smart machines.

- `create:rose_quartz`: One nether quartz and eight redstone.
- `create:sand_paper`: Paper and sand. Hold it and use it to polish the item in your other hand.
- `create:polished_rose_quartz`: Use sandpaper on rose quartz.
- `create:electron_tube`: Polished rose quartz on an iron sheet. Goes into every smart block.
- `create:deployer`: Acts like a player's hand: uses or places the item it holds on the block in front of it. Deployers on a belt run sequenced assembly.
- `create:precision_mechanism`: Made by sequenced assembly on a golden sheet with cogwheels and shafts placed by deployers; some results come out as scrap.
- `create:mechanical_arm`: Moves items between up to many targets you mark before placing it.
- `create:mechanical_crafter`: Crafters joined in a grid craft the big recipes that a crafting table cannot.
- `create:brass_funnel`: Moves whole stacks or a set count and filters items.
- `create:rotation_speed_controller`: Drives a large cogwheel on top at the speed you set, up to 256 RPM.

## Contraptions
A bearing, piston, pulley or gantry moves the blocks glued to it as one contraption; drills, saws and harvesters work while it moves.

- `create:mechanical_bearing`: Turns the structure glued to its face.
- `create:super_glue`: Glues blocks together so they move as one contraption.
- `create:mechanical_piston`: Pushes the structure in front of it out and back; add piston extension poles for range.
- `create:rope_pulley`: Lowers and raises the structure below it, like an elevator.
- `create:mechanical_harvester`: Harvests and replants grown crops as a contraption passes them.
- `create:portable_storage_interface`: Swaps items between a moving contraption and a fixed inventory.
- `create:redstone_link`: Sends redstone wirelessly to links with the same two frequency items.
- `create:linked_controller`: A handheld remote for redstone links, to drive contraptions by hand.

## Steam power
A boiler gives far more power than water wheels: steam engines on a heated fluid tank full of water.

- `create:steam_engine`: A golden sheet, andesite alloy and a copper block. Place it on a fluid tank with water and a blaze burner under it.
- `create:steam_whistle`: Plays a note on the boiler; its pitch follows its height.

## Trains
Trains carry items and players across the world on tracks, run by stations and schedules.

- `create:sturdy_sheet`: Made by sequenced assembly from powdered obsidian; the base of train parts.
- `create:railway_casing`: Sturdy sheets on brass casing. Train blocks are built from it.
- `create:track`: Train tracks, laid with curves by right-clicking two points.
- `create:track_station`: Where trains are assembled and stop.
- `create:controls`: The driver's seat of a train; a mob or blaze burner in front of it drives on a schedule.
- `create:schedule`: Tells a train where to go and when to wait.
- `create:track_signal`: Splits the track into sections so trains do not collide.

## Packages and logistics
Create 6 sends items as cardboard packages: packagers pack them, chain conveyors and trains carry them, and stock tickers request them.

- `create:cardboard`: The material of packages.
- `create:packager`: Packs items from the inventory it is attached to into an addressed package.
- `create:chain_conveyor`: Carries packages along chains between conveyors.
- `create:package_frogport`: Sends packages onto a chain conveyor and catches those addressed to it.
- `create:stock_link`: Joins the inventories next to it to a logistics network.
- `create:stock_ticker`: Shows the network's stock and requests items as packages.
- `create:factory_gauge`: Requests ingredients automatically when an item runs low.
