# MCTutor

MCTutor is a Forge 1.20.1 mod that turns a modpack into an in-game quest
tutorial. When you join a world it reads the installed mods' items, recipes,
advancements, dimensions and bosses, and writes a quest book for them:

- **A chapter per mod**, in lessons that each end with a goal. Quests follow
  the order the mod needs: the machine and the parts come before what they
  make. Bigger mods get more quests.
- **Main path** (optional): one chapter that walks through all the mods'
  lessons in five acts, from Basics to Endgame.
- **Links between mods**: a quest that uses another mod's key item recommends
  that mod's quest first. Links never lock a quest.
- **Quest cards**: what to do (**How**), a passage from the mod's guide
  (**Guide**), what it leads to (**Next**), the recipe, a checklist, and
  buttons for **Show in JEI** (when JEI is installed) and **Ask tutor**.

Progress is checked automatically: the items you hold or craft, the blocks you
place or use, the screens you open, small builds you finish, the dimensions you
enter, the creatures you kill and your advancements. Only core quests lock the
quests after them; side quests and reading pages can be skipped.

With a DeepSeek API key, MCTutor also rewrites each chapter in the background
with an AI tutor, using the mod's guide, and checks every step it writes
against the game. Without a key the book is built from the game alone.

## Setup

Build the mod with **JDK 17** and put the jar in your modpack's `mods` folder:

```powershell
cd mc-mod
.\gradlew.bat build
```

The jar is `mc-mod/build/libs/mctutor-1.0.0.jar`.

For the AI tutor, add your DeepSeek key to `config/mctutor.properties` in the
game folder:

```properties
deepseek.api_key=<your key>
```

Add `quests.main_path=true` to the same file to show the main path chapter.

## Using the quest book

Open the book with **K** or the **Q** button above the inventory.

- The left page lists the chapters, each with a progress bar.
- A chapter shows its summary and its lessons. A lesson shows its quests as a
  path from top to bottom; small icons under a quest point to quests it needs
  from other lessons or other mods.
- Click a quest for its card. **Continue** opens the next quest you can do;
  **Pin** shows it in the corner of the game screen.
- **Pack map** (under the chapter list) shows the mods and the links between
  them; drag to move, scroll to zoom, click a mod to open its chapter.
- The book reopens where you left it in each world.

| Node shape | Quest |
|---|---|
| Square | Get or craft an item |
| Circle | Place, build, use, visit, read or another task |
| Star | The lesson's milestone |
| Hexagon | Defeat a boss |

| Frame colour | Meaning |
|---|---|
| Green | Done |
| Yellow | Available |
| Grey | Locked |

Newly unlocked quests flash once, and a yellow dot marks their chapter and
lesson. A finished quest shows a toast; a finished lesson shows a **Lesson
complete** panel with the next lesson.

| Key | What it does |
|---|---|
| **K** | Open or close the quest book |
| **Pin the current objective** (set it in Controls) | Show or hide the pinned quest |
| Arrow keys | Move between quests or lessons |
| **Enter** | Open the chosen lesson; Next lesson on the Lesson complete panel |
| **Tab**, **Shift+Tab** | Next or previous lesson |
| **Backspace** | Go back a page |

The **Sounds** button under the chapter list turns the book's sounds off and
on.

## Commands

| Command | What it does |
|---|---|
| `/aitutor <question>` | Ask the tutor about the modpack (needs the API key) |
| `/aitutor quests rebuild` | Rebuild the whole quest book |
| `/aitutor quests rebuild <modid>` | Rebuild one mod's chapter |

## For developers

See [ARCHITECTURE.md](ARCHITECTURE.md) for how the mod is built.
