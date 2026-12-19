package de.mox.foodlog

import de.mox.foodlog.data.food.FoodProduct
import de.mox.foodlog.data.food.LocalFoods
import de.mox.foodlog.data.food.Portions
import de.mox.foodlog.data.food.Relevance
import de.mox.foodlog.data.food.Scored
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class LocalFoodsTest {
    private val bls = LocalFoods.parse(File("src/main/assets/bls.tsv").readLines())
    private val swiss = LocalFoods.parse(File("src/main/assets/swiss.tsv").readLines())

    @Test fun tablesLoad() {
        assertTrue(bls.size > 7000)
        assertTrue(swiss.size > 1200)
    }

    @Test fun findsDoenerInBothTables() {
        assertTrue(LocalFoods.rankOf(bls, "döner").any { it.name.startsWith("Döner Kebab") })
        assertTrue(LocalFoods.rankOf(swiss, "kebab").any { it.name.startsWith("Kebab") })
    }

    @Test fun portionsForCommonDishes() {
        assertEquals(450.0, Portions.forName("Döner Kebab, Fladenbrot gefüllt mit Grillfleisch (Kalb/Rind), Rohkost und Sauce")!!, 0.0)
        assertEquals(450.0, Portions.forName("Kebab im Fladenbrot")!!, 0.0)
        assertEquals(350.0, Portions.forName("Pizza Margherita, gebacken")!!, 0.0)
        assertEquals(60.0, Portions.forName("Hühnerei, Vollei, roh")!!, 0.0)
        assertNull(Portions.forName("Geflügel Dönerfleisch, gegrillt"))
        assertNull(Portions.forName("Teigwaren, trocken"))
    }

    @Test fun mergePutsLocalTablesFirstAndDropsRepeats() {
        fun p(name: String, src: String, kcal: Double = 100.0) = FoodProduct("x$name", name, null, kcal, 0.0, 0.0, 0.0, 0.0, null, src)
        val hits = listOf(
            Scored(p("Kebab im Fladenbrot", "CH"), 3.0, 1),
            Scored(p("Döner", "OFF"), 4.0, 2),
            Scored(p("Döner", "OFF"), 4.0, 2),
            Scored(p("Döner Kebab", "BLS"), 4.0, 0),
        )
        val merged = Relevance.merge(hits).map { it.product.source }
        assertEquals(listOf("BLS", "CH", "OFF"), merged)
    }
}
