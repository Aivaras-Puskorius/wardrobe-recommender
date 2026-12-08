package app.wardrobe.domain.model

/** One piece of clothing in the user's wardrobe. */
data class ClothingItem(
    val id: String,
    val name: String,
    val garment: Garment,
    val color: ItemColor,
    val material: Material,
    val fit: Fit,
    val warmth: Warmth,
    val seasons: Set<Season>,
    /** The file name of the item's photo in the app's photo folder, or null to show the garment illustration. */
    val photo: String?,
    val pattern: Pattern = Pattern.PLAIN,
    /** A patterned item's other color, different from [color]. Null for a plain item. */
    val secondColor: ItemColor? = null,
) {
    val category: Category get() = garment.category

    /** The colors the outfit rules read: the main color, then the second one if there is one. */
    val colors: List<ItemColor> = listOfNotNull(color, secondColor)
}

/** The four categories an outfit is built from. */
enum class Category { TOP, BOTTOM, FOOTWEAR, OUTERWEAR }

/**
 * The kind of garment. It decides the category and the illustration shown when an item has no photo.
 *
 * @param defaultMaterial what a new item of this garment starts with in the form.
 * @param defaultWarmth the same for warmth.
 * @param defaultPattern the same for the pattern.
 *
 * WARN: Room saves each item's garment by its name. Renaming or removing a value makes saved items unreadable, so
 * only add values. A build from before a value was added crashes on items that use it, so never install an older
 * build over a phone with real items.
 */
enum class Garment(
    val category: Category,
    val defaultMaterial: Material,
    val defaultWarmth: Warmth,
    val defaultPattern: Pattern = Pattern.PLAIN,
) {
    T_SHIRT(Category.TOP, Material.COTTON, Warmth.LIGHT),
    TANK_TOP(Category.TOP, Material.COTTON, Warmth.LIGHT),
    POLO(Category.TOP, Material.COTTON, Warmth.LIGHT),
    LONG_SLEEVE(Category.TOP, Material.COTTON, Warmth.MEDIUM),
    SHIRT(Category.TOP, Material.COTTON, Warmth.MEDIUM),
    FLANNEL_SHIRT(Category.TOP, Material.COTTON, Warmth.MEDIUM, Pattern.CHECKED),
    TURTLENECK(Category.TOP, Material.COTTON, Warmth.MEDIUM),
    SWEATSHIRT(Category.TOP, Material.COTTON, Warmth.MEDIUM),
    HOODIE(Category.TOP, Material.COTTON, Warmth.WARM),
    SWEATER(Category.TOP, Material.WOOL, Warmth.WARM),
    JEANS(Category.BOTTOM, Material.DENIM, Warmth.MEDIUM),
    TROUSERS(Category.BOTTOM, Material.COTTON, Warmth.MEDIUM),
    SWEATPANTS(Category.BOTTOM, Material.COTTON, Warmth.MEDIUM),
    SHORTS(Category.BOTTOM, Material.COTTON, Warmth.LIGHT),
    SKIRT(Category.BOTTOM, Material.COTTON, Warmth.LIGHT),
    SNEAKERS(Category.FOOTWEAR, Material.SYNTHETIC, Warmth.LIGHT),
    SHOES(Category.FOOTWEAR, Material.LEATHER, Warmth.MEDIUM),
    BOOTS(Category.FOOTWEAR, Material.LEATHER, Warmth.WARM),
    JACKET(Category.OUTERWEAR, Material.SYNTHETIC, Warmth.MEDIUM),
    FLEECE(Category.OUTERWEAR, Material.SYNTHETIC, Warmth.MEDIUM),
    COAT(Category.OUTERWEAR, Material.WOOL, Warmth.WARM),
}

/** The main fabric. The user sets it, since recognition doesn't guess it. */
enum class Material { COTTON, LINEN, WOOL, DENIM, LEATHER, SYNTHETIC, WATERPROOF }

/**
 * What a garment's surface shows. [GRAPHIC] is a picture or motif on a plain base, [ALL_OVER] any other repeating
 * pattern, such as flowers or camouflage. The user sets it, since recognition doesn't guess it.
 *
 * WARN: Room saves patterns by name, so add values but never rename or remove one. [Garment] says why.
 */
enum class Pattern { PLAIN, STRIPED, CHECKED, GRAPHIC, ALL_OVER }

/** How a garment sits on the body. Footwear has no fit and is always [REGULAR]. */
enum class Fit { FITTED, REGULAR, LOOSE, OVERSIZED }

/** How warm a garment is. The user sets it, since a photo can't show it. */
enum class Warmth { LIGHT, MEDIUM, WARM }

enum class Season { SPRING, SUMMER, AUTUMN, WINTER }
