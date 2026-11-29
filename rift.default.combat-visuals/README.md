# rift.default.combat-visuals

Provides the basic combat feedback elements: hitsplats, health bars, prayer icons, and skulls.

## Usage

```kotlin
import rift.components.Praying
import rift.components.Skulled
import rift.components.HitSplats
import rift.components.HealthBar
import rift.components.HitSplat
import co.playrift.default.combatvisuals.CombatVisuals

// hitsplats
val hits = mutableListOf(
  HitSplat(
    amount = 7,
    type = CombatVisuals.Hitsplat.damage.hitsplat,
    source = attacker
  )
)

val hitsplats = HitSplats(hits)
target.addComponent(hitsplats)

// health bar
target.addComponent(
  HealthBar(
    healthbar = CombatVisuals.HealthBar.health30.healthBar,
    currentPercentage = 80
  )
)

// overhead prayer
player.addComponent(
  Praying(
    overhead = CombatVisuals.Overhead.protect_melee.overhead
  )
)

// overhead skull
player.addComponent(
  Skulled(
    overhead = CombatVisuals.Overhead.white_skull.overhead
  )
)
```

- **Hitsplats**: `damage`, `block`, `poison`, `venom`, `disease`, `disease_blocked`, `heal` (and the variants other
  players see, `damage_others`, `block_others`, `poison_others`, and the maximum hits `damage_max`, `poison_max`).
- **Health bars**: `health`, `shield`, `armour` and `charge`, each with a 30, 40, 50, 60, 80, 100, 120 or 140 pixel variant.
- **Prayer icons**: `protect_melee`, `protect_ranged`, `protect_magic`, `retribution`, `smite`, `redemption`,
  `protect_ranged_magic`, `protect_melee_ranged`, `protect_melee_magic`, `protect_all`, `wrath`, `soul_split`,
  `deflect_melee`, `deflect_ranged`, `deflect_magic`, `deflect_melee_prerelease`, `deflect_ranged_prerelease`,
  `deflect_magic_prerelease`, `gambit`, `rebuke`, `purge`, `vindication`, `ruinous_power_backing_0`,
  `ruinous_power_backing_1`.
- **Skulls**: `white_skull`, `red_skull`, `high_risk_skull`, `forinthry_surge_skull`, `deadman_skull`,
  `deadman_skull_keys_1` to `deadman_skull_keys_5`, `forinthry_surge_deadman_skull`,
  `forinthry_surge_deadman_skull_keys_1` to `forinthry_surge_deadman_skull_keys_5`, `bounty_hunter_unskulled_risk_1` to
  `bounty_hunter_unskulled_risk_5`, `bounty_hunter_skulled_risk_1` to `bounty_hunter_skulled_risk_5`.
