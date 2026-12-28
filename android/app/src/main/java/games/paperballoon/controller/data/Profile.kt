package games.paperballoon.controller.data

import android.content.Context
import androidx.core.content.edit

/**
 * The player's shared identity — just a name, picked once and handed to every game
 * (CONTRACT.md §1). Color is deliberately NOT part of the native identity: each game owns its own color
 * (it resolves slot-conflicts), so the launcher stays out of it.
 */
data class Profile(val name: String)

/**
 * The dice button generates an "Adjective Noun" name on demand.
 * English-only by design (v1): gamer tags read as English across all
 * our locales, and it sidesteps a per-culture review of 500+ combos. Every word is
 * ≤7 chars so "Adjective Noun" always fits the 16-char name limit. Keep this
 * list in sync with the iOS FunnyName in Models.swift.
 */
object FunnyName {
  private val ADJECTIVES = listOf(
    "Sneaky", "Turbo", "Wobbly", "Grumpy", "Sleepy", "Sparkly",
    "Chunky", "Zesty", "Feral", "Mighty", "Salty", "Cosmic",
    "Fluffy", "Rowdy", "Spicy", "Jolly", "Bouncy", "Cheeky",
    "Groovy", "Snazzy", "Wacky", "Zippy", "Plucky", "Silly",
  )
  private val NOUNS = listOf(
    "Otter", "Pigeon", "Waffle", "Noodle", "Muffin", "Goblin",
    "Wizard", "Llama", "Gecko", "Taco", "Yeti", "Panda",
    "Nugget", "Pickle", "Walrus", "Cactus", "Toaster", "Raccoon",
    "Narwhal", "Penguin", "Hamster", "Biscuit", "Wombat", "Falcon",
  )

  /** e.g. "Grumpy Waffle". Always non-blank and ≤16 chars. */
  fun random(): String = "${ADJECTIVES.random()} ${NOUNS.random()}"
}

object ProfileStore {
  // Backup includes this file by name — res/xml/backup_rules.xml + data_extraction_rules.xml.
  private const val PREFS = "pb_profile"
  private const val KEY_NAME = "name"

  /** Stable fallback for the game bridge if the saved name disappears during play. */
  private val fallback by lazy { Profile(FunnyName.random()) }

  /** The saved name. Null until the player has picked one: older installs may have an auto-generated name. */
  fun picked(context: Context): Profile? =
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
      .getString(KEY_NAME, null)?.takeIf { it.isNotBlank() }?.let(::Profile)

  fun load(context: Context): Profile = picked(context) ?: fallback

  fun save(context: Context, profile: Profile) {
    context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit {
      putString(KEY_NAME, profile.name)
    }
  }
}
