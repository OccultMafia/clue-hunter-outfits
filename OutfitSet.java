import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import net.runelite.api.EquipmentInventorySlot;
import net.runelite.api.coords.WorldPoint;

/** The four sets, from the saved wiki pages in guides/. */
enum OutfitSet {
    CORRUPTED("Corrupted armour", "Corrupted_armour.wiki",
            pieces(Items.CORRUPTED_HELM, Items.CORRUPTED_PLATEBODY, Items.CORRUPTED_PLATELEGS,
                    Items.CORRUPTED_PLATESKIRT, Items.CORRUPTED_KITESHIELD),
            Step.talk("corrupted-helm", 2577, 3059, 3484, 0)
                    .handIn(Items.BOWL_OF_HOT_WATER, Items.SOFT_CLAY, Items.LEATHER_BOOTS)
                    .tele(Tele.worn(Items.glory(), EquipmentInventorySlot.AMULET, "Edgeville"))
                    .pieces(Items.CORRUPTED_HELM)
                    .note("Abbot Langley, Edgeville Monastery"),
            Step.talk("corrupted-body", 2882, 3229, 3437, 0)
                    .handIn(Items.PESTLE_AND_MORTAR, Items.AIR_RUNE)
                    .tele(Tele.tab(Items.VARROCK_TAB))
                    .pieces(Items.CORRUPTED_PLATEBODY)
                    .note("Horvik, Varrock"),
            Step.talk("corrupted-legs", 2876, 3316, 3175, 0)
                    .handIn(Items.ACORN, Items.BONES)
                    .tele(Tele.worn(Items.glory(), EquipmentInventorySlot.AMULET, "Al Kharid"))
                    .pieces(Items.CORRUPTED_PLATELEGS, Items.CORRUPTED_PLATESKIRT)
                    .note("Louie Legs, Al Kharid"),
            Step.talk("corrupted-shield", 1357, 2702, 3473, 0)
                    .handIn(Items.VIAL, Items.OAK_LOGS)
                    .tele(Tele.tab(Items.CAMELOT_TAB))
                    .pieces(Items.CORRUPTED_KITESHIELD)
                    .note("Phantuwti Fanstuwi Farsight, Seers' Village")),

    RUIN("Robes of Ruin", "Robes_of_Ruin.wiki",
            pieces(Items.HOOD_OF_RUIN, Items.ROBE_TOP_OF_RUIN, Items.ROBE_BOTTOM_OF_RUIN, Items.GLOVES_OF_RUIN,
                    Items.SOCKS_OF_RUIN, Items.CLOAK_OF_RUIN, Items.INFINITE_MONEY_BAG),
            Step.dig("ruin-dig", 3190, 3165, 0).exact()
                    .carry(Items.AMULET_OF_DEFENCE, Items.BLUE_DYE, Items.BOWL, Items.CHAOS_RUNE,
                            Items.EMERALD_AMULET, Items.FEATHER, Items.FIRE_TIARA, Items.FISH_FOOD, Items.HAMMER,
                            Items.LEATHER_COWL, Items.MIND_TIARA, Items.PIE_SHELL, Items.POISONED_FISH_FOOD,
                            Items.POTATO, Items.PURPLE_DYE, Items.RAW_BEEF, Items.RAW_RAT_MEAT, Items.RAW_SARDINE,
                            Items.RED_BEAD, Items.REDBERRIES, Items.REDBERRY_PIE, Items.SHRIMPS, Items.STEEL_ARROW,
                            Items.STEEL_SCIMITAR, Items.TIN_ORE, Items.WATER_RUNE)
                    .travelWear(Items.IRON_CHAINBODY)
                    .wear(Items.wealth())
                    .tele(Tele.tab(Items.LUMBRIDGE_TAB))
                    .success("You've found a new special clue")
                    .note("3190,3165: east of the Water Altar ruins, between a square rock and a fallen log (confirmed in game); then Continue the dialogue"),
            Step.vault("ruin-vault", 3191, 9825, 0, "Panic", "No", "Beckon", "Laugh", "Shrug", "Cry", "Spin",
                    "Yes", "Think", "Dance", "Blow Kiss", "Wave", "Bow", "Panic", "Headbang", "Jump for Joy", "Angry")
                    .after("ruin-dig")
                    .bankAfterTeleport()
                    .tele(Tele.worn(Items.wealth(), EquipmentInventorySlot.RING, "Grand Exchange").near(new WorldPoint(3164, 3487, 0)))
                    .success("It's time to take your reward")
                    .pieces(Items.HOOD_OF_RUIN, Items.ROBE_TOP_OF_RUIN, Items.ROBE_BOTTOM_OF_RUIN, Items.GLOVES_OF_RUIN,
                            Items.SOCKS_OF_RUIN, Items.CLOAK_OF_RUIN, Items.INFINITE_MONEY_BAG)
                    .note("3191,9825 by the vault gates, Varrock west bank basement (confirmed by the user)")),

    ORNATE("Ornate armour", "Ornate_armour.wiki",
            pieces(Items.ORNATE_HELM, Items.ORNATE_TOP, Items.ORNATE_LEGS, Items.ORNATE_GLOVES,
                    Items.ORNATE_BOOTS, Items.ORNATE_CAPE),
            Step.dig("ornate-gloves", 2977, 3194, 0)
                    .carry(Items.PIE_DISH)
                    .tele(Tele.worn(Items.glory(), EquipmentInventorySlot.AMULET, "Draynor Village"))
                    .pieces(Items.ORNATE_GLOVES, Items.ORNATE_BOOTS)
                    .note("2977,3194 near Skippy, SE of Rimmington (from the user; 2985,3192 also worked once)"),
            Step.dig("ornate-legs", 2991, 3295, 0)
                    .carry(Items.RAW_HERRING)
                    .tele(Tele.tab(Items.FALADOR_TAB))
                    .pieces(Items.ORNATE_LEGS)
                    .note("2991,3295 east of the Air Altar ruins (from the user; 2989,3291 also worked once)"),
            Step.emotes("ornate-top", 3034, 3518, 0, "Shrug", "Cheer")
                    .tele(Tele.worn(Items.glory(), EquipmentInventorySlot.AMULET, "Edgeville"))
                    .pieces(Items.ORNATE_TOP)
                    .note("3034,3518 east of the Black Knights' Fortress (from the user)"),
            Step.dig("ornate-cape", 3235, 3631, 0).wilderness()
                    .carry(Items.GOBLIN_MAIL)
                    .wear(Items.wealth())
                    .tele(Tele.worn(Items.burning(), EquipmentInventorySlot.AMULET, "Chaos Temple", "Okay"))
                    .exit(Tele.worn(Items.wealth(), EquipmentInventorySlot.RING, "Grand Exchange"))
                    .pieces(Items.ORNATE_CAPE)
                    .note("3235,3631 by the Chaos Temple, Wilderness level 14 (from the user)"),
            Step.emotes("ornate-helm", 3246, 3362, 0, "Bow", "Yes", "Clap").exact()
                    .carry(Items.PLAIN_PIZZA, Items.CHEESE, Items.WOODEN_SHIELD)
                    .tele(Tele.tab(Items.VARROCK_TAB))
                    .fail("no use to me")
                    .pieces(Items.ORNATE_HELM)
                    .note("3246,3362 south of Varrock (from the user); only pizza, cheese and the wooden shield carried, nothing worn")),

    CLUE_HUNTER("Clue hunter outfit", "Clue_hunter_outfit.wiki",
            pieces(Items.HELM_OF_RAEDWALD, Items.CLUE_HUNTER_GARB, Items.CLUE_HUNTER_TROUSERS,
                    Items.CLUE_HUNTER_GLOVES, Items.CLUE_HUNTER_BOOTS, Items.CLUE_HUNTER_CLOAK),
            Step.dig("ch-gloves", 2579, 3378, 0).radius(0)
                    .tele(Tele.worn(Items.skills(), EquipmentInventorySlot.AMULET, "Fishing Guild"))
                    .pieces(Items.CLUE_HUNTER_GLOVES, Items.CLUE_HUNTER_BOOTS)
                    .note("SW of the Fishing Guild (confirmed 2579,3378)"),
            // No Kourend castle tab (needs Client of Kourend): glory to Draynor, then the walker
            // sails with Veos from Port Sarim.
            Step.dig("ch-garb", 1595, 3628, 0).radius(0)
                    .tele(Tele.worn(Items.glory(), EquipmentInventorySlot.AMULET, "Draynor Village"))
                    .pieces(Items.CLUE_HUNTER_GARB)
                    .note("NE of Shayzien East minecart station (confirmed 1595,3628)"),
            // The Tai Bwo Wannai scroll doesn't work: glory to Karamja (Brimhaven), then walk west.
            Step.dig("ch-trousers", 2819, 3126, 0).radius(0)
                    .tele(Tele.worn(Items.glory(), EquipmentInventorySlot.AMULET, "Karamja"))
                    .pieces(Items.CLUE_HUNTER_TROUSERS)
                    .note("Pothole Dungeon entrance, N of Tai Bwo Wannai (confirmed 2819,3126)"),
            // The Watchtower tab's Yanille teleport needs the Watchtower quest: Khazard tab, walk west.
            Step.dig("ch-cloak", 2614, 3065, 0).radius(0)
                    .tele(Tele.tab(Items.KHAZARD_TAB))
                    .pieces(Items.CLUE_HUNTER_CLOAK)
                    .note("SE of Yanille (confirmed 2614,3065)"),
            Step.dig("ch-helm", 2590, 3231, 0).radius(0)
                    .carry(Items.NATURE_RUNE, Items.LEATHER_BOOTS, Items.SUPERANTIPOISON_1)
                    .tele(Tele.tab(Items.ARDOUGNE_TAB))
                    .pieces(Items.HELM_OF_RAEDWALD)
                    .note("E of the Clock Tower (confirmed 2590,3231)"));

    final String title;
    final String guide;
    final List<Item> pieces;
    final List<Step> steps;

    OutfitSet(String title, String guide, List<Item> pieces, Step... steps) {
        this.title = title;
        this.guide = "guides/" + guide;
        this.pieces = pieces;
        this.steps = Collections.unmodifiableList(Arrays.asList(steps));
    }

    private static List<Item> pieces(Item... items) {
        return Collections.unmodifiableList(Arrays.asList(items));
    }

    Step step(String id) {
        for (Step s : steps) {
            if (s.id.equals(id)) return s;
        }
        return null;
    }
}
