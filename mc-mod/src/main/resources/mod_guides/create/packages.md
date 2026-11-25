---
title: Create: packages, stock and shops
sources: https://wiki.createmod.net/users/cc-tweaked-integration/logistics/packager, https://wiki.createmod.net/users/cc-tweaked-integration/logistics/package-frogport, https://wiki.createmod.net/users/cc-tweaked-integration/logistics/postbox, https://wiki.createmod.net/users/cc-tweaked-integration/logistics/stock-ticker, https://wiki.createmod.net/users/cc-tweaked-integration/logistics/table-cloth
aliases: Create, 机械动力, Create mod
---
## Cardboard and the packager (纸板 / 打包机)
Cardboard (`create:cardboard`; four make a `create:cardboard_block`, which crafts back into four) is the material of Create's package logistics and of cardboard armor. `create:packager` is crafted from an iron ingot, a block of cardboard and redstone. It packs items from the inventory it is attached to into a cardboard package that carries an address, and unpacks packages sent to it.

## Package frogport and postbox (青蛙港 / 邮箱)
`create:package_frogport` is crafted from a slimeball, an item vault and andesite alloy. It sends packages onto a chain conveyor and catches packages from it; buttons in its window choose whether it only sends, or sends packages with other addresses and receives those addressed to it. A postbox (`create:white_postbox` and other colours, from dye, a barrel and andesite alloy) does the same with trains: it puts packages on a train that stops at the station and takes off those addressed to it.

## Chain conveyor (链式传送带)
`create:chain_conveyor` is crafted from andesite casing and a large cogwheel (2 per craft). Chain conveyors are linked to each other with chains and carry packages between frogports along the chain; they need rotation.

## Stock link, stock ticker and requests (仓储链接器 / 仓储终端)
`create:stock_link` (a transmitter and an item vault) joins the inventories next to it to a logistics network. `create:stock_ticker` (glass, a stock link and a gold ingot) shows the stock of every inventory in its network and requests items from it: the items are packed and sent as packages with the address you give. `create:redstone_requester` (redstone, a stock link and an iron ingot) makes the same request on a redstone signal.

## Factory gauge (工厂仪表)
`create:factory_gauge` is crafted from a stock link and a precision mechanism (2 per craft). Placed on a packager, it watches the stock of one item and, when it runs low, automatically requests the ingredients from the network so a factory refills it.

## Table cloth shops (桌布 / 商店)
Table cloths (`create:white_table_cloth` and other colours, from wool and andesite alloy, 2 per craft) are placed on blocks as decoration or as a shop. As a shop a table cloth offers up to nine items for a price tag item and count; buyers pay at it and the wares are delivered as packages from the network.
