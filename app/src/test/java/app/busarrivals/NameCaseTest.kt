package app.busarrivals

import app.busarrivals.data.NameCase
import app.busarrivals.data.Names
import org.junit.Assert.assertEquals
import org.junit.Test

class NameCaseTest {
    private fun t(s: String) = NameCase.tidy(s)

    @Test fun capitalsBecomeMixedCase() {
        assertEquals("Hill Road", t("HILL ROAD"))
        assertEquals("Shek Tong Tsui UC Complex", t("SHEK TONG TSUI UC COMPLEX"))
        assertEquals("Hung Hom Station", t("HUNG HOM STATION"))
        assertEquals("Queen's Road West", t("QUEEN'S ROAD WEST"))
        assertEquals("Des Voeux Rd Central", t("DES VOEUX RD CENTRAL"))
        assertEquals("Dr Sun Yat-Sen Museum", t("DR SUN YAT-SEN MUSEUM"))
    }

    @Test fun abbreviationsAndBrandsStay() {
        assertEquals("Tuen Mun Road BBI (Kowloon Bound)", t("TUEN MUN ROAD BBI (KOWLOON BOUND)"))
        assertEquals("T.K.O. Industrial Est. Bus Terminus", t("T.K.O. INDUSTRIAL EST. BUS TERMINUS"))
        assertEquals("HK & KLN Chiu Chow School, Sai Yee St", t("HK & KLN CHIU CHOW SCHOOL, SAI YEE ST"))
        assertEquals("YOHO Mall II", t("YOHO MALL II"))
        assertEquals("Fanling Station (Cir.) [PM]", t("FANLING STATION (CIR.) [PM]"))
        assertEquals("Nam Cheong Station (V Walk)", t("NAM CHEONG STATION (V WALK)"))
        assertEquals("Jao Tsung-I Academy", t("JAO TSUNG-I ACADEMY"))
        assertEquals("Shui Chuen O B/T", t("SHUI CHUEN O B/T"))
    }

    @Test fun smallWordsAndCantoneseNames() {
        assertEquals("The HK Soc. for the Blind", t("THE HK SOC. FOR THE BLIND"))
        assertEquals("Villa by the Park", t("VILLA BY THE PARK"))
        assertEquals("Ma On Shan Plaza", t("MA ON SHAN PLAZA"))
        assertEquals("Tseung Kwan O Station", t("TSEUNG KWAN O STATION"))
        assertEquals("To Kwa Wan", t("TO KWA WAN"))
        assertEquals("Tsuen Wan (The Mall)", t("TSUEN WAN (THE MALL)"))
        assertEquals("1st Street", t("1ST STREET"))
        assertEquals("Argyle Street, The Astrid", t("ARGYLE STREET, THE ASTRID"))
        assertEquals("EMSD Headquarters", t("EMSD HEADQUARTERS"))
    }

    @Test fun mixedCaseIsLeftAlone() {
        assertEquals("LOHAS Park", t("LOHAS Park"))
        assertEquals("Kai Tak -AIRSIDE (via Sung Wong Toi Station)", t("Kai Tak -AIRSIDE (via Sung Wong Toi Station)"))
        assertEquals("Kwun Tong (apm)", t("KWUN TONG (apm)"))
        assertEquals("Cheung Sha Wan (Hoi Tat Estate)(Circular)", t("CHEUNG SHA WAN (HOI TAT ESTATE)(Circular)"))
        assertEquals("", t(""))
    }

    @Test fun savedNamesReadTidiedAndSaveAsGiven() {
        val n = app.busarrivals.data.json.decodeFromString(Names.serializer(), """{"en":"HILL ROAD","tc":"山道"}""")
        assertEquals("Hill Road", n.en)
        assertEquals("""{"en":"HILL ROAD","tc":"山道"}""", app.busarrivals.data.json.encodeToString(Names.serializer(), n))
    }
}
