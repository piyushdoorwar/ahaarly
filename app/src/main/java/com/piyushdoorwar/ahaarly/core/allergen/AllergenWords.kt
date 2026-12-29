package com.piyushdoorwar.ahaarly.core.allergen

/** AW-10: one allergy's words and the phrases ignored for it. */
internal data class AllergenList(val words: List<String>, val ignored: List<String> = emptyList())

/** AW-10: one table, versioned with the app. Ingredients and foods that are the allergen, not dishes. */
internal object AllergenWords {
    /** Counts for peanuts and tree nuts, and reads as "nuts": the pack does not say which. */
    val genericNut = listOf("nut", "mixed nuts", "dry fruit", "mewa")
    private val genericNutIgnored = listOf("betel nut", "areca nut", "nut meg", "coco nut")

    private fun list(words: String, ignored: String = "") = AllergenList(
        words.split(", "), ignored.split(", ").filter(String::isNotBlank),
    )

    private fun nuts(list: AllergenList) = AllergenList(list.words + genericNut, list.ignored + genericNutIgnored)

    val byAllergy: Map<String, AllergenList> = mapOf(
        "peanuts" to nuts(list("peanut, groundnut, ground nut, monkey nut, arachis, moongphali, mungfali, मूंगफली")),
        "tree_nuts" to nuts(list(
            "almond, badam, बादाम, cashew, kaju, काजू, walnut, akhrot, अखरोट, pistachio, pista, पिस्ता, hazelnut, pecan, " +
                "macadamia, brazil nut, pine nut, chilgoza, chestnut, chironji, marzipan, praline, gianduja",
            "water chestnut")),
        "milk" to list(
            "milk, dairy, milk solids, whey, casein, caseinate, lactose, butter, buttermilk, butterscotch, ghee, cream, " +
                "cheese, paneer, curd, dahi, yogurt, yoghurt, khoya, khoa, mawa, malai, chhena, chena, lassi, chaas, " +
                "chhaas, rabri, shrikhand, makhan, makkhan, doodh, dudh, दूध, दही, पनीर, घी, मक्खन, मलाई, खोया, मावा, " +
                "छाछ, लस्सी",
            "coconut milk, coconut cream, cream of coconut, coconut butter, soy milk, soya milk, almond milk, oat milk, " +
                "rice milk, cashew milk, peanut milk, peanut butter, almond butter, cashew butter, nut butter, " +
                "cocoa butter, shea butter, kokum butter, mango butter, apple butter, butter beans, cream of tartar, " +
                "milk thistle, नारियल दूध, नारियल का दूध, सोया दूध"),
        "egg" to list(
            "egg, egg white, egg yolk, albumen, egg albumin, mayonnaise, mayo, meringue, omelette, omelet, lysozyme, " +
                "anda, anday, ande, अंडा, अंडे, अण्डा",
            "eggless mayonnaise, eggless mayo, vegan mayonnaise, vegan mayo, egg replacer, egg plant"),
        "fish" to list(
            "fish, anchovy, anchovies, sardine, tuna, salmon, cod, mackerel, bangda, pomfret, surmai, kingfish, rohu, " +
                "katla, hilsa, ilish, bombil, machli, machhli, मछली"),
        "shellfish" to list(
            "crustacean, shellfish, shrimp, prawn, crab, lobster, crayfish, krill, jhinga, झींगा, kekda, केकड़ा",
            "crab apple"),
        "molluscs" to list(
            "mollusc, mollusk, shellfish, mussel, oyster, clam, squid, calamari, octopus, scallop, snail, cuttlefish, whelk",
            "oyster mushroom"),
        "gluten" to list(
            "wheat, gluten, barley, rye, oat, spelt, semolina, suji, sooji, rava, maida, atta, durum, emmer, khapli, " +
                "triticale, seitan, bulgur, couscous, dalia, malt, malt extract, गेहूं, गेहूँ, मैदा, सूजी, आटा",
            "rice atta, ragi atta, bajra atta, jowar atta, maize atta, corn atta, kuttu atta, singhara atta, rice rava, " +
                "idli rava, rice semolina, corn semolina, wheat glucose syrup, wheat dextrose, wheat maltodextrin, " +
                "barley glucose syrup"),
        "soy" to list("soy, soya, soybean, soyabean, soya bean, tofu, edamame, tempeh, miso, सोया, सोयाबीन"),
        "sesame" to list("sesame, til, tahini, gingelly, benne, तिल"),
        "mustard" to list("mustard, sarson, rai, kasundi, सरसों, राई"),
        "celery" to list("celery, celeriac"),
        "lupin" to list("lupin, lupine"),
        "sulphites" to list("sulphite, sulfite, sulphur dioxide, sulfur dioxide, metabisulphite, metabisulfite, bisulphite, bisulfite"),
    )

    /** AW-10a: breads that are usually wheat, and the words that say this one is not. */
    val wheatBreads = "roti, chapati, chapatti, phulka, paratha, naan, kulcha, puri, bhatura, bread, रोटी, चपाती, पराठा".split(", ")
    val otherGrains = "bajra, jowar, ragi, rice, maize, makki, corn, kuttu, singhara, gluten free".split(", ")
    val foodJoiners = listOf("and", "with")
}
