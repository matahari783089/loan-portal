# Third-party integrations: free test options

Checked on 8 December 2026. Sign-up terms change, so confirm each one when you register.
Since 17 Dec 2026, the features using ABN Lookup (LP-5), DocuSign and Dropbox Sign (LP-8) and the title search (LP-7)
are postponed until after the MVP ([backlog](backlog.md#post-mvp)); their entries stay for reference.
Keep every key, secret and GUID in environment variables or a git-ignored `.env` file. Never commit them,
and never paste them into a prompt.

| Service                    | Provider                                      | Free option                                                     | Use in loan-portal                                                  |
|----------------------------|-----------------------------------------------|-----------------------------------------------------------------|---------------------------------------------------------------------|
| Business verification      | **ABN Lookup** (Australian Business Register) | Free web services, register for a GUID                          | Verify a business borrower's ABN, entity name and GST status        |
| E-signature                | **DocuSign**                                  | Free developer account in the demo environment; does not expire | Send the loan contract for signing; webhook (Connect) on completion |
| E-signature (alternative)  | **Dropbox Sign**                              | Free `test_mode` on every endpoint; documents are watermarked   | Simpler second provider, behind the same interface                  |
| Valuation / AVM            | **Domain Developer API**                      | Self-serve sign-up; sandbox host published                      | Price estimate for the security property                            |
| Property data (no sign-up) | **Microburbs**                                | Public sandbox, key is the word `test`; limited sample data     | Quick start, and an MCP server to try on MCP day                    |
| Title search               | None self-serve                               | No free Australian title API (see below)                        | Contract-first stub with WireMock                                   |

## ABN Lookup (free)

- Register at abr.business.gov.au → Web services → Register. You receive a GUID by email.
- JSON endpoints, for example `https://abr.business.gov.au/json/AbnDetails.aspx?abn=<abn>&guid=<guid>`
  (also `AcnDetails` and `MatchingNames`). The JSON service wraps its reply in a JavaScript callback,
  so strip the `callback(...)` wrapper before parsing.
- Good first integration: small, free, real data, and relevant to business lending.

## DocuSign (free developer account)

- Sign up for a free developer account. It runs in DocuSign's demo (non-production) environment,
  has most enterprise features enabled and does not expire.
- Envelopes sent from the developer account are **not legally valid**, which is what you want for testing.
- Base URL for the demo environment: `https://demo.docusign.net/restapi`. Use JWT grant authentication
  for a server-to-server integration. There is an official Java SDK (`docusign-esign-java`).
- Webhooks: DocuSign Connect can call your service when an envelope is completed. For local testing,
  poll the envelope status instead, or expose your service with a tunnel.

## Dropbox Sign (free test mode)

- Create a free account in the developer portal and get an API key.
- Every endpoint works free with `test_mode=1`. Test documents are watermarked and not legally binding.
- Official Java SDK available. Useful for practising "one interface, two providers" (a Strategy pattern).

## Domain Developer API (valuation)

- Self-serve: sign up at developer.domain.com.au, create a project and get keys.
- Hosts: production `https://api.domain.com.au/`, sandbox `https://api.domain.com.au/sandbox/`.
- Flow: address → Domain property id (address/property search) → `GET /v1/properties/{propertyId}/priceEstimate`
  (lower, mid and upper estimate, plus a confidence indicator).
- **Check which packages your free project can call.** Price estimation may need approval or a paid plan.
  If it is not available, use the sandbox responses, or fall back to Microburbs plus a WireMock stub.
- Domain data has attribution and usage rules; read them before showing data in the UI.

## Microburbs (no sign-up sandbox)

- Base URL `https://api.microburbs.com.au/v1/`, header `Authorization: Bearer test`.
- The sandbox covers nine sample suburbs (one per state and territory, e.g. Bondi NSW, St Kilda VIC)
  and one sample property per state.
- It also publishes an MCP endpoint (`https://api.microburbs.com.au/mcp`): a ready-made MCP server to
  connect to Claude Code before you write your own.
- Check its terms of use before relying on the data.

## Title search: no free API, so stub it

- **PEXA**: test credentials require a signed PEXA API agreement.
- **Brokers** (InfoTrack, Dye & Durham / GlobalX, LANDATA, and others): API access comes with a commercial account.
- **NSW LRS**: free searches (for example street address to title reference) are on its website only, not as an API.
- **Plan**: design the title service contract-first (`title-api.yml`), have an agent generate realistic
  WireMock stubs (clear title, title with mortgage, caveat, owner-name mismatch, not found), and build
  against those. This is how teams work when a vendor sandbox isn't available, and it's worth saying so at interview.

## Costs to keep in mind

- Claude Code needs a Claude subscription (Pro or Max) or an Anthropic API key.
- The Claude GitHub Actions (PR review, security review) call the API with your key, so each run costs money.
  Use them on pull requests only, and set a spending limit in the Anthropic Console.
