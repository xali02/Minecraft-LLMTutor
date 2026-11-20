---
title: Create: power and stress
sources: https://www.mcmod.cn/item/330128.html, https://www.mcmod.cn/item/227791.html, https://www.mcmod.cn/item/196531.html, https://www.mcmod.cn/item/396896.html, https://www.mcmod.cn/item/608196.html, https://www.mcmod.cn/item/396864.html, https://www.mcmod.cn/item/227772.html, https://www.mcmod.cn/item/196528.html
aliases: Create, 机械动力, Create mod
---
## Stress and RPM (应力与转速)
Stress, measured in stress units (SU), is Create's stand-in for torque. Power sources provide stress capacity, machines consume stress impact, and shafts or cogwheels that only carry rotation cost nothing. Values scale with speed: a component's SU per RPM times its RPM gives its total. Stress is never stored. If the total impact on a connected network exceeds total capacity, the whole network overstresses and every machine on it stops until you add capacity or remove load. Lowering the speed of heavy consumers with gearing lowers their load, which is a cheap way to run more machines from one source. Wear engineer's goggles to read the numbers.

## Hand crank (手摇曲柄)
`create:hand_crank` is the simplest power source: three planks over one andesite alloy. Right-click to turn it; it spins at 32 RPM and supplies 256 SU while you keep using it, and sneak-right-click turns it the other way. Each use drains a little hunger. It is fine for testing a press or making a few sheets, but not for automation, because it stops as soon as you let go. Move to a water wheel or windmill for continuous power.

## Water wheel (水车)
`create:water_wheel` is crafted from eight planks around a shaft, and `create:large_water_wheel` from eight planks around a water wheel. Place it so flowing water runs across one of its faces; it then turns at 8 RPM and provides 256 SU. All water touching it must push the same way: streams flowing in opposite directions cancel and the wheel will not turn. Adding more water sources to the same wheel does not raise its output, so build several wheels on a shared shaft instead. Right-clicking with any plank reskins the wheel without using the plank.

## Windmill bearing (风车轴承)
`create:windmill_bearing` (wooden slab, stone, shaft) turns a structure of sails into power. Put `create:white_sail` blocks, sail frames or wool in front of it; wool must be joined with `create:super_glue`. At least 8 sail blocks are needed to start. Speed is the number of sail blocks divided by 8 (rounded down, 1 to 16 RPM) and output is that value times 512 SU, maxing out at 128 sail blocks. Right-click the bearing with an empty hand to assemble the windmill and start it; right-click again to turn it back into blocks. A windmill needs open space around it to rotate.

## Steam engine and boiler (蒸汽引擎 / 锅炉)
`create:steam_engine` is crafted from a golden sheet, andesite alloy and a copper block. Place it on the side of a `create:fluid_tank`, which turns the tank into a boiler, then place a shaft in front of the engine. The boiler needs water pumped into it and heat from blaze burners underneath: a normally fuelled burner gives 1 heat and a superheated one 2. The boiler's level depends on heat, water supply and tank size, and its power is shared among the attached engines. One engine can deliver up to 16384 SU, running at 16 to 64 RPM, so you need about one engine per boiler level; extra engines only split the same power.

## Gearbox, clutch and gearshift (十字齿轮箱 / 离合器 / 反转齿轮箱)
`create:gearbox` (four cogwheels around andesite casing) joins shafts that point along different horizontal axes, so it can turn a line 90 degrees or split it; a shaft passing straight through comes out spinning the opposite way. `create:vertical_gearbox` is its vertical counterpart and converts 1:1 with the normal gearbox. `create:clutch` is crafted from andesite casing, a shaft and redstone, and `create:gearshift` from andesite casing, a cogwheel and redstone; both are redstone-controlled inline blocks for stopping or reversing a line without breaking shafts. Check their Ponder scenes for exact behaviour.

## Speedometer and stressometer (转速表 / 应力表)
`create:speedometer` (compass on andesite casing) displays the RPM of the line it sits on; converting it shapeless gives `create:stressometer`, which shows how much of the network's stress capacity is in use. Put them inline like a shaft. With engineer's goggles on you can read exact values from the gauges and from machines directly. If machines suddenly stop and the gauge is at zero remaining, the network is overstressed: add another source or slow the consumers down.
