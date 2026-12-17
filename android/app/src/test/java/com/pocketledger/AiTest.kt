package com.pocketledger

import com.pocketledger.data.Account
import com.pocketledger.data.AiContext
import com.pocketledger.data.AiHttpResult
import com.pocketledger.data.AiKind
import com.pocketledger.data.AiParseResult
import com.pocketledger.data.AiProvider
import com.pocketledger.data.AiSchema
import com.pocketledger.data.AiTransport
import com.pocketledger.data.CloudAi
import com.pocketledger.data.InstallmentPlan
import com.pocketledger.data.Person
import com.pocketledger.data.Presets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException
import java.time.LocalDate

class AiTest {
    private val today = LocalDate.of(2026, 12, 16)
    private val ctx = AiContext(
        accounts = Presets.accounts(),
        categories = Presets.categories(),
        people = listOf(Person(id = "per_ahmed", name = "Ahmed")),
        plans = listOf(
            InstallmentPlan(
                id = "plan_phone", title = "Phone", totalCents = 12000_00,
                installmentCents = 1000_00, count = 12,
            ),
        ),
        today = today,
        defaultAccountId = "acc_cash",
    )

    @Before fun reset() = CloudAi.resetCooldowns()

    @Test fun validatesMultiItemArabicSentence() {
        val json = """{"actions":[
          {"kind":"lend","amount":500,"person_name":"أحمد","new_person":true,
           "account_id":"acc_cash","note":"سلف","date":"2026-12-16","confidence":0.95},
          {"kind":"expense","amount":85,"category_id":"cat_food",
           "account_id":"acc_cash","note":"قهوة","date":"2026-12-15","confidence":0.9}
        ]}"""
        val v = AiSchema.validate(json, ctx)
        assertNotNull(v)
        assertEquals(2, v!!.actions.size)
        val lend = v.actions[0]
        assertEquals(AiKind.LEND, lend.kind)
        assertEquals(500_00L, lend.amountCents)
        assertTrue(lend.newPerson)
        assertEquals(AiKind.EXPENSE, v.actions[1].kind)
        assertEquals("cat_food", v.actions[1].categoryId)
        assertEquals(today.minusDays(1).toEpochDay(), v.actions[1].dateEpochDay)
    }

    @Test fun mapsKnownPersonAndPlan() {
        val json = """{"actions":[
          {"kind":"repayment","amount":200,"person_id":"per_ahmed","person_name":"Ahmed"},
          {"kind":"installment_payment","amount":1000,"plan_title":"Phone"}
        ]}"""
        val v = AiSchema.validate(json, ctx)!!
        assertEquals("per_ahmed", v.actions[0].personId)
        assertEquals(false, v.actions[0].newPerson)
        assertEquals("plan_phone", v.actions[1].planId)
    }

    @Test fun installmentPlanValidation() {
        val json = """{"actions":[{"kind":"installment_plan","amount":24000,"total":24000,
          "down_payment":4000,"installment_amount":2000,"count":10,
          "plan_title":"Laptop","category_id":"cat_shopping",
          "start_date":"2027-01-01"}]}"""
        val v = AiSchema.validate(json, ctx)!!
        val a = v.actions.single()
        assertEquals(AiKind.INSTALLMENT_PLAN, a.kind)
        assertEquals(24000_00L, a.totalCents)
        assertEquals(4000_00L, a.downPaymentCents)
        assertEquals(10, a.count)
        // Invalid count is dropped with a warning, not silently repaired.
        val bad = AiSchema.validate(
            """{"actions":[{"kind":"installment_plan","total":1000,"count":0}]}""", ctx,
        )!!
        assertTrue(bad.actions.isEmpty())
        assertTrue(bad.warnings.isNotEmpty())
    }

    @Test fun rejectsGarbageAndBadAmounts() {
        assertNull(AiSchema.validate("not json at all", ctx))
        assertNull(AiSchema.validate("""{"nope":1}""", ctx))
        val v = AiSchema.validate(
            """{"actions":[
              {"kind":"expense","amount":-50,"category_id":"cat_food"},
              {"kind":"expense","amount":0,"category_id":"cat_food"},
              {"kind":"mystery","amount":10},
              {"kind":"lend","amount":100}
            ]}""", ctx,
        )!!
        assertTrue(v.actions.isEmpty())
        assertEquals(4, v.warnings.size)
    }

    @Test fun unknownCategoryAndAccountWarnAndDefault() {
        val v = AiSchema.validate(
            """{"actions":[{"kind":"expense","amount":50,
              "category_id":"cat_nope","account_id":"acc_nope","date":"16/12/2026"}]}""",
            ctx,
        )!!
        val a = v.actions.single()
        assertEquals("cat_other", a.categoryId)
        assertEquals("acc_cash", a.accountId)
        assertEquals(today.toEpochDay(), a.dateEpochDay)
        assertTrue(a.warnings.size >= 3)
    }

    @Test fun explicitEmptyIsValid() {
        val v = AiSchema.validate("""{"actions":[]}""", ctx)!!
        assertTrue(v.explicitEmpty)
        assertTrue(v.actions.isEmpty())
    }

    @Test fun extractsJsonFromFencesAndThinkBlocks() {
        val wrapped = "<think>reasoning…</think>\n```json\n" +
            """{"actions":[{"kind":"income","amount":15000,"category_id":"cat_salary"}]}""" +
            "\n```"
        val v = AiSchema.validate(wrapped, ctx)!!
        assertEquals(AiKind.INCOME, v.actions.single().kind)
        assertEquals(15000_00L, v.actions.single().amountCents)
    }

    @Test fun extractsProviderEnvelopes() {
        val gemini = """{"candidates":[{"content":{"parts":[{"text":"{\"actions\":[]}"}]}}]}"""
        assertEquals("""{"actions":[]}""", CloudAi.extractText(AiProvider.GEMINI, gemini))
        val groq = """{"choices":[{"message":{"content":"{\"actions\":[]}"}}]}"""
        assertEquals("""{"actions":[]}""", CloudAi.extractText(AiProvider.GROQ, groq))
        assertNull(CloudAi.extractText(AiProvider.GEMINI, """{"error":{}}"""))
        assertNull(CloudAi.extractText(AiProvider.GROQ, "garbage"))
    }

    private fun geminiOk(actionsJson: String) = AiHttpResult(
        200,
        """{"candidates":[{"content":{"parts":[{"text":${org.json.JSONObject.quote(actionsJson)}}]}}]}""",
    )

    private fun groqOk(actionsJson: String) = AiHttpResult(
        200,
        """{"choices":[{"message":{"content":${org.json.JSONObject.quote(actionsJson)}}}] }""",
    )

    @Test fun geminiPrimarySuccess() {
        val transport = AiTransport { url, _, _ ->
            assertTrue(url.contains("generativelanguage"))
            geminiOk("""{"actions":[{"kind":"expense","amount":85,"category_id":"cat_food"}]}""")
        }
        val r = CloudAi.parseBlocking("coffee 85", ctx, "g-key", "q-key", transport)
        assertTrue(r is AiParseResult.Success)
        assertEquals(AiProvider.GEMINI, (r as AiParseResult.Success).provider)
    }

    @Test fun fallsBackToGroqOn429AndGarbage() {
        var calls = 0
        val transport = AiTransport { url, _, _ ->
            calls++
            if (url.contains("generativelanguage")) {
                AiHttpResult(429, "rate limited", retryAfterSec = 120)
            } else {
                groqOk("""{"actions":[{"kind":"expense","amount":85,"category_id":"cat_food"}]}""")
            }
        }
        val r = CloudAi.parseBlocking("coffee 85", ctx, "g", "q", transport, nowMs = 1_000)
        assertTrue(r is AiParseResult.Success)
        assertEquals(AiProvider.GROQ, (r as AiParseResult.Success).provider)
        assertEquals(2, calls)

        // Garbage output from Gemini also falls back.
        CloudAi.resetCooldowns()
        val garbage = AiTransport { url, _, _ ->
            if (url.contains("generativelanguage")) geminiOk("I cannot do that")
            else groqOk("""{"actions":[{"kind":"income","amount":100,"category_id":"cat_salary"}]}""")
        }
        val r2 = CloudAi.parseBlocking("salary 100", ctx, "g", "q", garbage)
        assertTrue(r2 is AiParseResult.Success)
        assertEquals(AiProvider.GROQ, (r2 as AiParseResult.Success).provider)
    }

    @Test fun cooldownSkipsRateLimitedProvider() {
        val seen = mutableListOf<String>()
        val transport = AiTransport { url, _, _ ->
            seen += if (url.contains("generativelanguage")) "gemini" else "groq"
            if (url.contains("generativelanguage")) AiHttpResult(429, "", retryAfterSec = 600)
            else groqOk("""{"actions":[{"kind":"expense","amount":10,"category_id":"cat_food"}]}""")
        }
        CloudAi.parseBlocking("x 10", ctx, "g", "q", transport, nowMs = 0)
        seen.clear()
        // Within cooldown: Groq goes first and succeeds, Gemini untouched.
        val r = CloudAi.parseBlocking("x 10", ctx, "g", "q", transport, nowMs = 60_000)
        assertTrue(r is AiParseResult.Success)
        assertEquals(listOf("groq"), seen)
    }

    @Test fun allProvidersDownAndNoKeys() {
        val down = AiTransport { _, _, _ -> throw IOException("offline") }
        val r = CloudAi.parseBlocking("coffee 85", ctx, "g", "q", down)
        assertEquals(AiParseResult.Failure("all_failed"), r)
        val noKeys = CloudAi.parseBlocking("coffee 85", ctx, null, "  ", down)
        assertEquals(AiParseResult.Failure("no_keys"), noKeys)
        // Explicit empty from Gemini does not burn Groq.
        var groqCalled = false
        val empty = AiTransport { url, _, _ ->
            if (url.contains("groq")) { groqCalled = true; groqOk("""{"actions":[]}""") }
            else geminiOk("""{"actions":[]}""")
        }
        val r3 = CloudAi.parseBlocking("hello", ctx, "g", "q", empty)
        assertEquals(AiParseResult.Failure("empty"), r3)
        assertEquals(false, groqCalled)
    }

    @Test fun promptContainsNamesNotBalances() {
        val prompt = CloudAi.buildPrompt("سلفت أحمد 500", ctx)
        assertTrue(prompt.contains("Ahmed"))
        assertTrue(prompt.contains("acc_cash"))
        assertTrue(prompt.contains("cat_food"))
        assertTrue(prompt.contains("2026-12-16"))
    }
}
