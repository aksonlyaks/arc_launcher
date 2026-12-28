package com.arc.launcher.data

/**
 * Payment and banking apps: edge lighting and the notch hide while one is open. Some of these apps refuse to
 * work, or warn, when anything is drawn over them.
 */
object PaymentApps {
    val KNOWN = setOf(
        "com.google.android.apps.nbu.paisa.user", // Google Pay
        "com.phonepe.app", "net.one97.paytm", "in.org.npci.upiapp", // PhonePe, Paytm, BHIM
        "in.amazon.mShop.android.shopping", "com.dreamplug.androidapp", "com.mobikwik_new", // Amazon Pay, CRED, MobiKwik
        "com.freecharge.android", "money.super.payments", "com.whatsapp.w4b.payments",
        "com.sbi.lotusintouch", "com.sbi.SBIFreedomPlus", "com.snapwork.hdfc", "com.hdfcbank.payzapp",
        "com.csam.icici.bank.imobile", "com.axis.mobile", "com.msf.kbank.mobile", "com.bankofbaroda.mconnect",
        "com.pnb.pnbone", "com.canarabank.mobility", "com.kotak811mobilebankingapp.instantsavingsupiscanandpayrecharge",
        "com.idfcfirstbank.optimus", "com.yesbank.iris", "com.fss.unbipay", "com.infrasofttech.indianBank",
        "com.paypal.android.p2pmobile", "com.google.android.apps.walletnfcrel", "com.samsung.android.spay",
    )

    private val WORDS = Regex("""(^|[._])(bank|banking|upi|pay|payments?|wallet)([._]|$)""", RegexOption.IGNORE_CASE)

    /** Looks like a payment or bank app by its package name. */
    fun likely(pkg: String) = pkg in KNOWN || WORDS.containsMatchIn(pkg)

    /** Whether to hide over [pkg]: likely ones unless the user turned them back on, plus any they added. */
    fun hidden(pkg: String, added: Set<String>, removed: Set<String>) = pkg in added || (likely(pkg) && pkg !in removed)
}
