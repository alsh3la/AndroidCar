package app.btplus.remote;

import android.content.Context;

import java.util.HashMap;
import java.util.Map;

/** The words of the app: English where they are used, and Arabic from here when the person chose it. */
final class T {
    private static final Map<String, String> ARABIC = new HashMap<String, String>();
    private static boolean arabic;

    private T() {}

    static void load(Context c) { arabic = c.getSharedPreferences("look", Context.MODE_PRIVATE).getBoolean("arabic", false); }

    static void setArabic(Context c, boolean on) {
        arabic = on;
        c.getSharedPreferences("look", Context.MODE_PRIVATE).edit().putBoolean("arabic", on).apply();
    }

    static boolean arabic() { return arabic; }

    static String of(String english) {
        String s = arabic ? ARABIC.get(english) : null;
        return s == null ? english : s;
    }

    static {
        String[] pairs = {
                "Player", "المشغّل", "Songs", "الأغاني", "Send", "إرسال",
                "Connect to your car", "اتصل بسيارتك",
                "1. Turn on this phone's hotspot and connect the car's screen to it. The same Wi-Fi works too.", "1. شغّل نقطة اتصال هذا الهاتف ووصّل شاشة السيارة بها. وتعمل أيضًا شبكة Wi-Fi نفسها.",
                "2. In the car, open Bluetooth+ > Setup > Phone link and turn it on.", "2. في السيارة افتح Bluetooth+ > الإعدادات > ربط الهاتف وشغّله.",
                "3. Type the 6 digit code that shows there.", "3. اكتب الرمز المكوّن من 6 أرقام الذي يظهر هناك.",
                "Code", "الرمز", "Connect", "اتصال",
                "Address, only if the car isn't found", "العنوان، فقط إذا لم يُعثر على السيارة",
                "Looking for the car…", "جارٍ البحث عن السيارة…",
                "The car wasn't found. Check the hotspot, or type the address that the car shows.", "لم يُعثر على السيارة. تحقق من نقطة الاتصال أو اكتب العنوان الظاهر في السيارة.",
                "That isn't an address.", "هذا ليس عنوانًا صحيحًا.",
                "The code has 6 digits.", "الرمز من 6 أرقام.",
                "Wrong code. The car may show a new one now.", "رمز خاطئ. قد يظهر رمز جديد في السيارة الآن.",
                "Connected", "متصل", "Connecting…", "جارٍ الاتصال…",
                "The car isn't answering. Is it on, and on your hotspot?", "السيارة لا تستجيب. هل هي مشغّلة ومتصلة بنقطة اتصالك؟",
                "Bluetooth+ in the car needs version 0.37 or newer.", "يحتاج Bluetooth+ في السيارة إلى الإصدار 0.37 أو أحدث.",
                "The car forgot this phone. Type the new code.", "نسيت السيارة هذا الهاتف. اكتب الرمز الجديد.",
                "Nothing is playing", "لا شيء يعمل الآن", "Play", "تشغيل", "Pause", "إيقاف مؤقت",
                "Next song", "الأغنية التالية", "Previous song", "الأغنية السابقة",
                "Shuffle on", "الترتيب العشوائي يعمل", "Shuffle off", "الترتيب العشوائي متوقف",
                "From the USB stick", "من فلاش USB", "Over Bluetooth", "عبر البلوتوث",
                "Search songs", "ابحث في الأغاني", "All songs", "كل الأغاني",
                "No songs on the car's USB stick.", "لا توجد أغانٍ على فلاش السيارة.", "Nothing found.", "لا نتائج.",
                "A place, a link or any text", "مكان أو رابط أو أي نص",
                "Navigate", "الملاحة", "Open page", "فتح الصفحة", "Copy to the car", "نسخ إلى السيارة",
                "Home", "المنزل", "Work", "العمل",
                "Send songs", "إرسال أغانٍ", "Play a video", "تشغيل فيديو",
                "In other apps, such as Google Maps, you can also use Share > Bluetooth+ Remote.", "من التطبيقات الأخرى مثل خرائط Google يمكنك أيضًا استخدام مشاركة > Bluetooth+ Remote.",
                "Type something first.", "اكتب شيئًا أولاً.", "That isn't a web link.", "هذا ليس رابط صفحة.",
                "The car is starting the way there.", "تبدأ السيارة الملاحة الآن.",
                "The car leaves directions to Grim. In the car, choose a map app in Setup > Map.", "تعتمد السيارة على Grim للاتجاهات. اختر تطبيق خرائط من الإعدادات > الخريطة في السيارة.",
                "Opened in the car.", "فُتح في السيارة.", "Copied to the car.", "نُسخ إلى السيارة.",
                "Set it in the car first, on the Map page.", "حدده أولاً في السيارة من صفحة الخريطة.",
                "Sent.", "تم الإرسال.", "Sending: ", "جارٍ الإرسال: ",
                "The car can't use this kind of file.", "لا تستطيع السيارة استخدام هذا النوع من الملفات.",
                "Videos have to be MP4.", "يجب أن يكون الفيديو بصيغة MP4.",
                "It is too big.", "حجمه كبير جدًا.", "There is no room in the car.", "لا توجد مساحة كافية في السيارة.",
                "There is no app for it in the car.", "لا يوجد تطبيق له في السيارة.",
                "It didn't work. Try again.", "لم ينجح ذلك. حاول مرة أخرى.",
                "The file couldn't be read.", "تعذرت قراءة الملف.",
                "Send to the car", "إرسال إلى السيارة", "Cancel", "إلغاء",
                "Menu", "القائمة", "Disconnect from this car", "قطع الربط بهذه السيارة",
                "The car didn't get that. Try again.", "لم يصل ذلك إلى السيارة. حاول مرة أخرى.",
                "Connect to the car first.", "اتصل بالسيارة أولاً.",
                "Send the car's log", "إرسال سجل السيارة",
                "Getting the car's log…", "جارٍ جلب سجل السيارة…",
                "Update Bluetooth+ in the car to 0.40 first.", "حدّث Bluetooth+ في السيارة إلى 0.40 أولاً.",
                "The car isn't connected.", "السيارة غير متصلة."
        };
        for (int i = 0; i < pairs.length; i += 2) ARABIC.put(pairs[i], pairs[i + 1]);
    }
}
