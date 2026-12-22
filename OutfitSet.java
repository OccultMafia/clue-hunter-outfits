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
            Step.dig("ornate-gloves", 2984, 3194, 0).radius(3)
                    .carry(Items.PIE_DISH)
                    .tele(Tele.worn(Items.glory(), EquipmentInventorySlot.AMULET, "Draynor Village"))
                    .pieces(Items.ORNATE_GLOVES, Items.ORNATE_BOOTS)
                    .note("South-east of Rimmington near Skippy; estimate"),
            Step.dig("ornate-legs", 2989, 3292, 0).radius(3)
                    .carry(Items.RAW_HERRING)
                    .tele(Tele.tab(Items.FALADOR_TAB))
                    .pieces(Items.ORNATE_LEGS)
                    .note("East of the Air Altar ruins, by a blue flower; estimate"),
            Step.emotes("ornate-top", 3035, 3518, 0, "Shrug", "Cheer").radius(1)
                    .tele(Tele.worn(Items.glory(), EquipmentInventorySlot.AMULET, "Edgeville"))
                    .pieces(Items.ORNATE_TOP)
                    .note("East of the Black Knights' Fortress (wiki square 3035,3518 r1.5)"),
            Step.dig("ornate-cape", 3236, 3608, 0).radius(3).wilderness()
                    .carry(Items.GOBLIN_MAIL)
                    .wear(Items.wealth())
                    .tele(Tele.worn(Items.burning(), EquipmentInventorySlot.AMULET, "Chaos Temple", "Okay"))
                    .exit(Tele.worn(Items.wealth(), EquipmentInventorySlot.RING, "Grand Exchange"))
                    .pieces(Items.ORNATE_CAPE)
                    .note("Chaos Temple entrance, Wilderness level 11-12 (temple at 3240,3608); estimate"),
            Step.emotes("ornate-helm", 3254, 3354, 0, "Bow", "Yes", "Clap").radius(2).exact()
                    .carry(Items.PLAIN_PIZZA, Items.CHEESE)
                    .wear(Items.one(Items.WOODEN_SHIELD))
                    .tele(Tele.tab(Items.VARROCK_TAB))
                    .fail("no use to me")
                    .pieces(Items.ORNATE_HELM)
                    .variant(Step.emotes("ornate-helm", 3254, 3354, 0, "Bow", "Yes", "Clap").radius(2).exact()
                            .carry(Items.PLAIN_PIZZA, Items.CHEESE, Items.WOODEN_SHIELD)
                            .tele(Tele.tab(Items.VARROCK_TAB))
                            .fail("no use to me")
                            .pieces(Items.ORNATE_HELM)
                            .note("Variant: shield carried, nothing worn (Crack the Clue II page)"))
                    .note("Between trees south of Varrock, east of the stone circle; shield worn (Ornate armour page); estimate")),

    CLUE_HUNTER("Clue hunter outfit", "Clue_hunter_outfit.wiki",
            pieces(Items.HELM_OF_RAEDWALD, Items.CLUE_HUNTER_GARB, Items.CLUE_HUNTER_TROUSERS,
                    Items.CLUE_HUNTER_GLOVES, Items.CLUE_HUNTER_BOOTS, Items.CLUE_HUNTER_CLOAK),
            Step.dig("ch-gloves", 2579, 3378, 0).radius(2)
                    .tele(Tele.worn(Items.skills(), EquipmentInventorySlot.AMULET, "Fishing Guild"))
                    .pieces(Items.CLUE_HUNTER_GLOVES, Items.CLUE_HUNTER_BOOTS)
                    .note("2 S, 1 W of the oak's SW corner, SW of the Fishing Guild (pin 2579,3378)"),
            Step.dig("ch-garb", 1595, 3628, 0).radius(2)
                    .tele(Tele.tab(Items.KOUREND_TAB))
                    .pieces(Items.CLUE_HUNTER_GARB)
                    .note("NE of Shayzien East minecart station (pin 1595,3628)"),
            Step.dig("ch-trousers", 2819, 3126, 0).radius(2)
                    .tele(Tele.tab(Items.TAI_BWO_WANNAI_SCROLL, "Teleport"))
                    .pieces(Items.CLUE_HUNTER_TROUSERS)
                    .note("Pothole Dungeon entrance, N of Tai Bwo Wannai (pin 2819,3126)"),
            Step.dig("ch-cloak", 2614, 3065, 0).radius(2)
                    .tele(Tele.tab(Items.WATCHTOWER_TAB, "Yanille"))
                    .pieces(Items.CLUE_HUNTER_CLOAK)
                    .note("Daisy by the left willow SE of Yanille (pin 2614,3065)"),
            Step.dig("ch-helm", 2590, 3231, 0).radius(2)
                    .carry(Items.NATURE_RUNE, Items.LEATHER_BOOTS, Items.SUPERANTIPOISON_1)
                    .tele(Tele.tab(Items.ARDOUGNE_TAB))
                    .pieces(Items.HELM_OF_RAEDWALD)
                    .note("Between the iron rocks by the cave E of the Clock Tower (pin 2590,3231)"));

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
