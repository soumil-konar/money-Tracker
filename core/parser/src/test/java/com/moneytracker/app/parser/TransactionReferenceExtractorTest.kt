package com.moneytracker.app.parser

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TransactionReferenceExtractorTest {

    @Test
    fun `reference label without a number yields no ref`() {
        assertNull(TransactionReferenceExtractor.extractReference("Rs 500 sent. Reference: Ramesh Kumar"))
    }

    @Test
    fun `two bodies with a bare Reference word do not share a ref`() {
        val first = TransactionReferenceExtractor.extractReference("Paid Rs 200 to Tea Stall. Reference: Tea")
        val second = TransactionReferenceExtractor.extractReference("Paid Rs 200 to Tea Stall. Reference for your records")
        assertNull(first)
        assertNull(second)
    }

    @Test
    fun `refund is not a reference label`() {
        assertNull(TransactionReferenceExtractor.extractReference("refund of Rs 500 processed"))
    }

    @Test
    fun `labelled references return the digits`() {
        assertEquals("427011234567", TransactionReferenceExtractor.extractReference("UPI Ref No 427011234567"))
        assertEquals("123456789012", TransactionReferenceExtractor.extractReference("Ref no. 123456789012"))
        assertEquals("312345678901", TransactionReferenceExtractor.extractReference("Reference No: 312345678901"))
        assertEquals("412345678901", TransactionReferenceExtractor.extractReference("RRN:412345678901"))
        assertEquals("512345678901", TransactionReferenceExtractor.extractReference("Ref#512345678901"))
    }

    @Test
    fun `sbi refno without a separator returns the digits`() {
        val body = "Dear UPI user A/C X6009 debited by 158.00 on date 07May26 trf to ZERODHA BROKING Refno 134847343423"
        assertEquals("134847343423", TransactionReferenceExtractor.extractReference(body))
    }

    @Test
    fun `joined RefNo and dotted Ref No return the digits`() {
        assertEquals("412345678901", TransactionReferenceExtractor.extractReference("UPI RefNo:412345678901"))
        assertEquals("412345678902", TransactionReferenceExtractor.extractReference("Ref.No.412345678902"))
    }

    @Test
    fun `alphanumeric utr is returned`() {
        assertEquals(
            "HDFCN52024010112345",
            TransactionReferenceExtractor.extractReference("UTR No. HDFCN52024010112345"),
        )
    }

    @Test
    fun `axis upi ledger slash format returns the digits`() {
        val body = """
            INR 33500.00 debited
            A/c no. XX6942
            02-05-26, 10:38:46
            UPI/P2A/103846333789/SHILPA SHRIPAD NAIK
            Not you? SMS BLOCKUPI Cust ID to 919951860002
            Axis Bank
        """.trimIndent()
        assertEquals("103846333789", TransactionReferenceExtractor.extractReference(body))
    }

    @Test
    fun `imps and upi slash formats return the digits`() {
        assertEquals("412345678901", TransactionReferenceExtractor.extractReference("IMPS/412345678901/RAMESH"))
        assertEquals("412345678902", TransactionReferenceExtractor.extractReference("UPI/DR/412345678902/NAME"))
    }

    @Test
    fun `null or blank body returns null`() {
        assertNull(TransactionReferenceExtractor.extractReference(null))
        assertNull(TransactionReferenceExtractor.extractReference("   "))
    }
}
