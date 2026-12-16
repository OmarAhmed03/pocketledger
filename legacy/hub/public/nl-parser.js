// PocketLedger natural-language parser — English + Egyptian Arabic.
// Pure local rules: instant, offline, zero battery/model cost. The Android
// app has the same logic in Kotlin (NaturalLanguageParser.kt) and only calls
// the on-device LLM when this parser is unsure.
// Examples: "spent 250 on groceries yesterday" · "coffee 85 and taxi 120"
//           "salary 15000" · "دفعت ٣٠٠ جنيه مواصلات امبارح" · "قبضت المرتب 15000"
(function (root) {
  const CATS = [
    ['Salary', ['salary', 'paycheck', 'مرتب', 'المرتب', 'راتب']],
    ['Freelance', ['freelance', 'client paid', 'فريلانس', 'شغل حر']],
    ['Gift', ['gift', 'هدية', 'عيدية']],
    ['Food', ['groceries', 'grocery', 'supermarket', 'restaurant', 'coffee', 'food', 'lunch', 'dinner',
      'breakfast', 'bakery', 'koshary', 'pizza', 'اكل', 'أكل', 'قهوة', 'مطعم', 'سوبر ماركت', 'سوبرماركت',
      'خضار', 'فاكهة', 'عيش', 'فطار', 'غدا', 'غداء', 'عشا', 'عشاء', 'كشري', 'لحمة', 'فراخ', 'سمك', 'حلويات']],
    ['Transport', ['taxi', 'uber', 'careem', 'bus', 'metro', 'train', 'fuel', 'gas', 'petrol', 'parking',
      'مواصلات', 'تاكسي', 'اوبر', 'أوبر', 'كريم', 'مترو', 'اتوبيس', 'أوتوبيس', 'بنزين', 'اجرة', 'أجرة', 'قطر']],
    ['Rent', ['rent', 'ايجار', 'إيجار', 'الايجار']],
    ['Bills', ['electricity', 'water bill', 'internet', 'phone bill', 'bill', 'recharge', 'فاتورة', 'فواتير',
      'كهربا', 'كهرباء', 'مياه', 'انترنت', 'إنترنت', 'نت', 'شحن', 'غاز']],
    ['Health', ['pharmacy', 'doctor', 'medicine', 'hospital', 'dentist', 'صيدلية', 'دكتور', 'دوا', 'دواء', 'علاج', 'مستشفى', 'اسنان']],
    ['Shopping', ['clothes', 'shoes', 'amazon', 'shopping', 'shirt', 'هدوم', 'ملابس', 'جزمة', 'حذاء', 'تسوق', 'امازون']],
    ['Fun', ['cinema', 'movie', 'game', 'netflix', 'concert', 'سينما', 'فيلم', 'لعبة', 'خروجة', 'فسحة']],
  ];
  const INCOME = ['received', 'got paid', 'income', 'earned', 'bonus', 'refund', 'salary', 'paycheck',
    'قبضت', 'استلمت', 'جالي', 'جاني', 'دخل', 'مكافأة', 'مكافاه', 'مرتب', 'راتب', 'هدية', 'عيدية', 'freelance'];
  const EXPENSE = ['spent', 'paid', 'bought', 'buy', 'pay', 'دفعت', 'اشتريت', 'صرفت', 'حاسبت', 'دفع'];
  const WORD_NUM = { one:1, two:2, three:3, four:4, five:5, six:6, seven:7, eight:8, nine:9, ten:10,
    twenty:20, thirty:30, forty:40, fifty:50, sixty:60, seventy:70, eighty:80, ninety:90, hundred:100,
    'واحد':1,'اتنين':2,'اثنين':2,'تلاتة':3,'ثلاثة':3,'اربعة':4,'أربعة':4,'خمسة':5,'ستة':6,'سبعة':7,'تمانية':8,'ثمانية':8,
    'تسعة':9,'عشرة':10,'عشرين':20,'تلاتين':30,'ثلاثين':30,'اربعين':40,'خمسين':50,'ستين':60,'سبعين':70,'تمانين':80,'تسعين':90,'مية':100,'مائة':100 };
  const WEEKDAYS = { sunday:0, monday:1, tuesday:2, wednesday:3, thursday:4, friday:5, saturday:6,
    'الاحد':0,'الأحد':0,'الاتنين':1,'الاثنين':1,'التلات':2,'الثلاثاء':2,'الاربع':3,'الأربعاء':3,'الخميس':4,'الجمعة':5,'السبت':6 };

  const normDigits = s => s.replace(/[٠-٩]/g, d => '٠١٢٣٤٥٦٧٨٩'.indexOf(d))
                           .replace(/[۰-۹]/g, d => '۰۱۲۳۴۵۶۷۸۹'.indexOf(d));
  const iso = d => d.toISOString().slice(0, 10);
  function shift(days) { const d = new Date(); d.setDate(d.getDate() + days); return iso(d); }

  function parseSegment(raw) {
    const text = normDigits(raw).trim();
    if (!text) return null;
    const low = text.toLowerCase();

    // --- amount: digits (with k / الف multiplier) or a number word ---
    let amount = null, amountText = '';
    const m = low.match(/(\d[\d,]*(?:\.\d+)?)\s*(k|الف|ألف|الاف|آلاف)?/);
    if (m) { amount = parseFloat(m[1].replace(/,/g, '')) * (m[2] ? 1000 : 1); amountText = m[0]; }
    else for (const [w, v] of Object.entries(WORD_NUM))
      if (new RegExp(`(^|\\s)${w}(\\s|$)`).test(low)) { amount = v; amountText = w; break; }
    if (!amount || amount <= 0) return null;

    // --- date ---
    let date = shift(0), dateExplicit = false;
    const ago = low.match(/(\d+)\s*(days? ago|ايام|أيام|يوم)/) || low.match(/من\s*(\d+)/);
    if (/yesterday|امبارح|أمس|امس/.test(low)) { date = shift(-1); dateExplicit = true; }
    else if (/tomorrow|بكرة|بكره|غدا|غداً/.test(low)) { date = shift(1); dateExplicit = true; }
    else if (/last week|الاسبوع اللي فات|الأسبوع الماضي/.test(low)) { date = shift(-7); dateExplicit = true; }
    else if (ago && /ago|من|ايام|أيام/.test(low)) { date = shift(-parseInt(ago[1], 10)); dateExplicit = true; }
    else if (/today|النهاردة|النهارده|اليوم/.test(low)) dateExplicit = true;
    else for (const [name, dow] of Object.entries(WEEKDAYS)) if (low.includes(name)) {
      const now = new Date(); let diff = (now.getDay() - dow + 7) % 7; if (diff === 0) diff = 7;
      date = shift(-diff); dateExplicit = true; break;
    }

    // --- category + type ---
    let category = 'Other', catKnown = false;
    for (const [cat, words] of CATS) if (words.some(w => low.includes(w))) { category = cat; catKnown = true; break; }
    const isIncome = INCOME.some(w => low.includes(w)) || ['Salary', 'Freelance', 'Gift'].includes(category);
    const typeExplicit = isIncome || EXPENSE.some(w => low.includes(w));
    const type = isIncome ? 'income' : 'expense';
    if (type === 'income' && !catKnown) category = 'Other';
    if (type === 'expense' && ['Salary', 'Freelance', 'Gift'].includes(category)) category = 'Other';

    // --- note: what's left after removing amount/currency/verbs/date words ---
    let note = text.replace(amountText, ' ')
      .replace(/\d+\s*days?\s*ago/gi, ' ')
      .replace(/\b(egp|usd|eur|pounds?|spent|paid|bought|buy|pay|received|got|on|for|at|yesterday|today|tomorrow)\b/gi, ' ')
      .replace(/(جنيه|جنيها|بـ|دفعت|اشتريت|صرفت|قبضت|استلمت|امبارح|النهاردة|النهارده|بكرة|بكره|على|في|من)/g, ' ')
      .replace(/\s+/g, ' ').trim().replace(/^[-–—:]+|[-–—:]+$/g, '').trim();
    if (!note) note = category;

    const confidence = Math.min(1, 0.5 + (catKnown ? 0.25 : 0) + (typeExplicit ? 0.15 : 0) + (dateExplicit ? 0.1 : 0));
    return { type, amountCents: Math.round(amount * 100), category, note, account: 'Cash',
             date, confidence, source: 'parser' };
  }

  function parseNaturalLanguage(input) {
    if (!input || !input.trim()) return [];
    // Split multi-transactions: "coffee 85 and taxi 120", "قهوة 85 و مواصلات 60"
    const parts = input.split(/\s*(?:;|\n|\band\b|\+)\s*/i)
                       .flatMap(p => p.split(/\s+و\s+/));
    const parsed = parts.map(parseSegment).filter(Boolean);
    return parsed.length ? parsed : [parseSegment(input)].filter(Boolean);
  }

  root.PocketNL = { parseNaturalLanguage };
  if (typeof module !== 'undefined') module.exports = { parseNaturalLanguage };
})(typeof window !== 'undefined' ? window : globalThis);
