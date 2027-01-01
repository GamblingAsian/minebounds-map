# MineBounds Map (Minecraft 26.4.1, Fabric)

Opens the [MineBounds world map](https://minebounds.com/worldmap) in full screen while you play, with an arrow
where you are that points the way you face.

## Get the jar

Download it from the [latest release](../../releases/latest) and put it in your `mods` folder with
Fabric Loader 0.20.1+ and Fabric API for 26.4.1. Minecraft 26.4.1 needs Java 25.

## Use

| Action | How |
| --- | --- |
| Open or close the map | `U`. It opens where you are |
| Move the map | Drag |
| Zoom | Scroll |
| Go to your arrow | `Space` |
| Set a waypoint | Right-click anywhere on the map, or a place's icon |
| Remove the waypoint | Right-click it. It also goes away when you get there |
| Delete a death marker | Right-click it on the map |
| Read about a place | Point at its icon, or click it to see everything |
| Find a place, mob, block or drop | Type in the search box, then press `Enter` or click a result |
| See what a flight or warp there costs | Click a place |
| Save a Shard Rock or Gem Rock | Hit it with your pickaxe |
| Remove a rock's marker | Click it, then press `Delete` |
| Choose what is on the map | Click the kinds in **Map Layers** |
| Check for and download a new version | `/updateworldmap` |

The key can be changed under **Options > Controls**. Your choice of layers is kept in `config/mineboundsmap.json`.

It shows the site's mines, special mines, camps, bosses, NPCs and shops, portals and spawn, with the mobs, drops,
blocks and opening times that the site gives. The site's flight points are left out. The search works like the
site's: names first, then mobs and blocks, then drops. Layers that are off are left out.

The map looks north-east, like the one on the site: up is north-east and right is south-east.

Prices follow the [wiki's travel page](https://minebounds.com/wiki/travel): gems for each block of the straight
line from where you are. If going to `/spawn` first makes it cheaper, the map says so. They are "about", because
the mod can't see your store rank, Flight Ticket or the extra for warping often, and because warps to
some mines end a bit away from their waystone. You can only warp to waystones that you have activated.

Mines above your rank show no warp, because the server doesn't allow it. Warps to mines below your rank are shown at half price, as the Familiar Paths milestone gives. If you don't have it
yet, set `familiarPaths` to `false` in `config/mineboundsmap.json`.

All settings are also in the [MineBounds Mod Menu](https://github.com/GamblingAsian/minebounds-mod-menu) (F8), if you have that mod.

## Waypoint

You can have one waypoint at a time. While you run, an orange marker shows where it is and how far. If it is out of
view, the marker is at the edge of the screen. It goes away when you are within 6 blocks, or when you close the game.

## Death markers

When you die and lose items, the map marks the spot with a red cross and lists what you lost. You also see the spot
while you play, like the waypoint. The marker goes away when you get items back from Vellius, when you have picked up
everything again, or when you right-click it. Markers are kept in `config/mineboundsmap-deaths.json`.

The server doesn't tell the mod about any of this, so it compares your inventory before and after. It can't see what you
lost from your Backpack. If an item you lost turns up in your inventory within 10 blocks of Vellius, it counts as bought back.

## Shard Rocks and Gem Rocks

The first time you hit one, the map saves a marker there: blue for Shard Rocks, purple for Gem Rocks. It also shows
the ones that others with this mod have hit, but none that nobody found. Yours are kept in `config/mineboundsmap-rocks.json`.

To share them, the mod sends the kind of each rock you hit and its coordinates to an online list, and gets the
whole list when you open the map. It never sends your name. `Delete` removes a rock for everyone. To keep yours to
yourself and see no one else's, set `shareRocks` to `false` in `config/mineboundsmap.json`. The list is a small
Cloudflare Worker, in the [rock-list](rock-list) folder.

## How it works

- The map belongs to MineBounds, so it is not in this repository or the jar. The game downloads it from
  minebounds.com when you first open it and keeps a copy in the `mineboundsmap` folder of your game. It only
  downloads it again when the site has a new one.
- What you see is drawn on your computer from the land that the site's map is made of, so it is sharp at every zoom.
  While you move, you briefly see a rougher version. If the land can't be read, you get the site's picture instead.
- The places, their icons and the map's position are read from the script behind the site's map. If the site changes, the
  map still opens, but the places may be missing. If the map's size changes too, the arrow stays off, because
  it could be in the wrong place.
- The arrow comes from your own coordinates. In places with their own coordinates, such as a private mine, it
  does not mean anything.
- It shows no other players and sends nothing to the Minecraft server.

## Is it allowed?

The [MineBounds rules](https://minebounds.com/rules) (read 2026-12-28) forbid minimaps that show other players.
This map only shows you. The rules don't mention maps like this one as allowed either, and ask players to open a
ticket when they aren't sure.

## Auto update

Every green build on the main branch publishes a release named after `version` in `gradle.properties`. The
mod checks it at launch, downloads a newer jar and swaps it in when the game closes. The repository must be
public.

To send a change to players, raise `version`. To build on your own computer: `./gradlew build` with JDK 25.
