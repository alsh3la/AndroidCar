package app.btplus.car;

/** The country of a phone number, from its first digits. Only for numbers that are written with one. */
final class Countries {
    /** Prefix, English name, Arabic name. */
    private static final String[] ALL = {
            "973", "Bahrain", "البحرين", "966", "Saudi Arabia", "السعودية", "971", "United Arab Emirates", "الإمارات", "965", "Kuwait", "الكويت",
            "974", "Qatar", "قطر", "968", "Oman", "عُمان", "967", "Yemen", "اليمن", "964", "Iraq", "العراق", "962", "Jordan", "الأردن",
            "961", "Lebanon", "لبنان", "963", "Syria", "سوريا", "970", "Palestine", "فلسطين", "972", "Israel", "إسرائيل", "20", "Egypt", "مصر",
            "249", "Sudan", "السودان", "212", "Morocco", "المغرب", "213", "Algeria", "الجزائر", "216", "Tunisia", "تونس", "218", "Libya", "ليبيا",
            "98", "Iran", "إيران", "90", "Turkey", "تركيا", "91", "India", "الهند", "92", "Pakistan", "باكستان", "880", "Bangladesh", "بنغلاديش",
            "94", "Sri Lanka", "سريلانكا", "977", "Nepal", "نيبال", "63", "Philippines", "الفلبين", "62", "Indonesia", "إندونيسيا",
            "60", "Malaysia", "ماليزيا", "65", "Singapore", "سنغافورة", "66", "Thailand", "تايلاند", "84", "Vietnam", "فيتنام", "86", "China", "الصين",
            "852", "Hong Kong", "هونغ كونغ", "81", "Japan", "اليابان", "82", "South Korea", "كوريا الجنوبية", "44", "United Kingdom", "المملكة المتحدة",
            "353", "Ireland", "أيرلندا", "33", "France", "فرنسا", "49", "Germany", "ألمانيا", "39", "Italy", "إيطاليا", "34", "Spain", "إسبانيا",
            "351", "Portugal", "البرتغال", "31", "Netherlands", "هولندا", "32", "Belgium", "بلجيكا", "41", "Switzerland", "سويسرا",
            "43", "Austria", "النمسا", "46", "Sweden", "السويد", "47", "Norway", "النرويج", "45", "Denmark", "الدنمارك", "358", "Finland", "فنلندا",
            "48", "Poland", "بولندا", "30", "Greece", "اليونان", "380", "Ukraine", "أوكرانيا", "61", "Australia", "أستراليا",
            "64", "New Zealand", "نيوزيلندا", "27", "South Africa", "جنوب أفريقيا", "234", "Nigeria", "نيجيريا", "254", "Kenya", "كينيا",
            "251", "Ethiopia", "إثيوبيا", "255", "Tanzania", "تنزانيا", "55", "Brazil", "البرازيل", "52", "Mexico", "المكسيك",
            // Shared by several countries, so the name says no more than the number does.
            "1", "North America", "أمريكا الشمالية", "7", "Russia or Kazakhstan", "روسيا أو كازاخستان"};

    private Countries() {}

    static String of(String number) {
        if (number == null) return null;
        String n = number.replaceAll("[^0-9+]", "");
        if (n.startsWith("+")) n = n.substring(1);
        else if (n.startsWith("00")) n = n.substring(2);
        else return null;
        for (int i = 0; i < ALL.length; i += 3) if (n.startsWith(ALL[i])) return ALL[i + (Words.arabic() ? 2 : 1)];
        return null;
    }
}
