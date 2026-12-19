package de.mox.foodlog.data.food

/** Usual amounts in grams for foods and dishes of the bundled tables, so the amount field does not always start at 100 g. Guide values. */
object Portions {
    private val rules: List<Pair<Regex, Double>> = listOf(
        // fast food and dishes
        "^(doner|kebab)(\\s|$)" to 450.0,
        "^pizza" to 350.0,
        "^hamburger doppelt" to 300.0,
        "^(cheeseburger|hamburger|burger)" to 220.0,
        "^hot dog" to 150.0,
        "^(croque|schnitzelbrot)" to 200.0,
        "^sandwich" to 180.0,
        "^flammkuchen" to 300.0,
        "^quiche|kuchen,? gebacken" to 180.0,
        "^(lasagne|fleischlasagne|gemuselasagne|cannelloni)" to 350.0,
        "^(risotto|pilzrisotto|tomatenrisotto|riz casimir|nasi goreng|bami goreng|chili con carne|alplermagronen|capuns|teigwarenauflauf)" to 350.0,
        "^fondue" to 250.0,
        "(suppe|minestrone|gazpacho|bouillon)" to 300.0,
        "^(rindsragout|schweinsragout|kalbsragout|lammragout|pferderagout)" to 250.0,
        "^(hackbraten|piccata|kalbspiccata|schweinspiccata)|piccata" to 200.0,
        "gratin" to 300.0,
        "^(rührei|ruhrei|eieromelette|mehlomelette)" to 150.0,
        "^(crepes|crêpes)" to 120.0,
        "^samosa" to 70.0,
        "^fruhlingsrolle" to 80.0,
        "^falafel" to 80.0,
        "^(tiramisu|schokoladenmousse)" to 120.0,
        "^(milchreis|griessbrei|haferbrei|birchermuesli|birchermuesli)" to 250.0,
        "(salat|coleslaw|taboule|crevettencocktail)" to 200.0,
        "^(kasesc?hnitte|fotzelschnitte)" to 200.0,
        "^wienerli im teig" to 80.0,
        // meat and sausages
        "^(bratwurst|currywurst|cervelat)" to 150.0,
        "^(wienerli|wiener|frankfurter|bockwurst)" to 100.0,
        // staples
        "^(huhnerei|hühnerei|ei)(\\s|$)" to 60.0,
        "^(brotchen|semmel|schrippe)" to 55.0,
        "^[a-z]*brot(\\s|$)" to 45.0,
        "^pommes" to 150.0,
        "^(teigwaren|nudeln|spaghetti|penne|pasta|makkaroni|fusilli).*(gekocht|gegart|zubereitet)" to 200.0,
        "^(reis|basmati).*(gekocht|gegart|zubereitet)" to 180.0,
        "^kartoffel.*(gekocht|gegart|pell)" to 200.0,
        "^joghurt" to 150.0,
        "^(milch|vollmilch|kuhmilch)(\\s|$)" to 200.0,
        // fruit
        "^apfel" to 180.0,
        "^(birne|orange|nektarine|pfirsich)" to 150.0,
        "^banane" to 120.0,
        "^(erdbeere|trauben|weintrauben)" to 150.0,
        // drinks and sweets
        "^bier" to 330.0,
        "^wein" to 150.0,
        "^(cola|limonade|eistee)" to 330.0,
        "^(apfelsaft|orangensaft|fruchtsaft|traubensaft)" to 200.0,
        "^(speiseeis|eiscreme)" to 100.0,
        "^(kartoffelchips|chips)" to 30.0,
        "schokolade" to 25.0,
    ).map { (r, g) -> Regex(r) to g }

    /** The usual portion in grams, or null when none is known (the amount then starts at 100 g). */
    fun forName(name: String): Double? {
        val n = Relevance.fold(name)
        return rules.firstOrNull { (r, _) -> r.containsMatchIn(n) }?.second
    }
}
