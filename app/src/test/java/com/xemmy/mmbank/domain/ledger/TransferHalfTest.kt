package com.xemmy.mmbank.domain.ledger

import com.xemmy.mmbank.domain.ledger.Half.DEDUCTION
import com.xemmy.mmbank.domain.ledger.Half.ORDER
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransferHalfTest {

    private fun half(text: String) = TransferHalf.of(text)

    @Test fun theBanksTwoArabicMessagesAreTheTwoHalves() {
        assertEquals(
            ORDER,
            half(
                "تم بنجاح تسجيل طلبك للتحويل النقدي عن طريق خدمة الإنترنت المصرفية الشخصية ل AED1288.00 " +
                    "من حسابك رقم XXX400400 بتاريخ. Nov 29 2026 10:08PM",
            ),
        )
        assertEquals(
            DEDUCTION,
            half("تم بنجاح إنجاز المعاملة رقم: Dr. مبلغ: AED 5500.00 على حسابك رقم. XXX400400 والرصيد المتاح هو AED 20000.00."),
        )
    }

    @Test fun englishOrderWordings() {
        listOf(
            "You have sent AED 500.00 to Sara Ali.",
            "You've successfully transferred AED 500 to Sara Ali",
            "AED 500.00 sent to Sara Ali from your account",
            "Your transfer request of AED 500.00 has been received",
            "AED 500 transferred from your account XXX0001",
            "Your transfer of AED 500.00 was successful",
        ).forEach { assertEquals(it, ORDER, half(it)) }
    }

    @Test fun englishDeductionWordings() {
        listOf(
            "AED 500.00 has been debited from your account XXX0001.",
            "An amount of AED 500.00 was deducted from your account",
            "Your account XXX0001 has been debited for AED 500.00 towards IPP transfer",
            "AED 500.00 debited from account XXX0001 for fund transfer",
            "AED 500 debited to your account XXX0001",
            "AED 500 was debited from your account XXX0001 at 10:15",
            "Dr. Amount: AED 500.00 on your account XXX0001",
        ).forEach { assertEquals(it, DEDUCTION, half(it)) }
    }

    @Test fun adviceAndHelpAfterTheAmountDoNotCount() {
        assertEquals(
            DEDUCTION,
            half("AED 500.00 has been debited from your account XXX0001. For queries call 600. Never share your card PIN."),
        )
        assertEquals(DEDUCTION, half("AED 500.00 has been debited from your account\nWith any bill or card call us"))
    }

    @Test fun aMessageThatSaysBothIsCompleteByItself() {
        assertNull(half("You have sent AED 500 to Sara. AED 500 has been debited from your account"))
    }

    @Test fun otherKindsOfPaymentAreNeverHalves() {
        listOf(
            "AED 200.00 was withdrawn from your account using ATM",
            "ATM cash withdrawal: AED 200.00 debited from your account",
            "Purchase of AED 75.50 debited from your account XXX0001",
            "Your card XXX1234 was debited AED 75.50",
            "AED 500 debited from your account for loan EMI",
            "AED 500.00 debited from your account for bill payment",
            "AED 389.00 has been debited from your account for payment to DU",
            "AED 30 deducted from your account: Salik recharge",
            "AED 40.00 debited from your account towards annual fee",
            "AED 99 debited from your account at NOON",
            "A monthly subscription of AED 39 was debited from your account",
            "Your refund of AED 50 has been debited",
            "تم خصم 75.50 درهم من بطاقتك 1234 لدى كارفور",
            "تم خصم قسط القرض بمبلغ AED 2500.00 من حسابك",
            "تم سحب AED 200.00 من حسابك عن طريق الصراف",
            "تم خصم رسوم بمبلغ AED 25.00 من حسابك",
        ).forEach { assertNull(it, half(it)) }
    }

    @Test fun nothingToReadIsNoHalf() {
        assertNull(half(""))
        assertNull(TransferHalf.of(null))
        assertNull(half("لقد تمّ تحويل راتبك AED62350.00 إلى حسابك رقم XXX400400"))
        assertNull(half("AED 25.00 at Salik"))
        // "Dr" before a name is a doctor, not a debit.
        assertNull(half("AED 300 paid to Dr Sara"))
    }

    @Test fun `a transfer is told apart from its fee and from other payments`() {
        assertTrue(TransferHalf.saysTransfer("IPP transfer of AED 500.00 has been processed from your account XXX0001"))
        assertTrue(TransferHalf.saysTransfer("تم تحويل AED 500.00 من حسابك"))
        assertFalse(TransferHalf.saysTransfer("AED 5.00 transfer fee has been debited"))
        assertFalse(TransferHalf.saysTransfer("AED 500.00 withdrawn at ATM. Transfer money in the app."))
        assertFalse(TransferHalf.saysTransfer("AED 500.00 spent at NOON. Never transfer money to strangers."))
    }
}
