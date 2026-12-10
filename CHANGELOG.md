# Changelog

## 0.0.1 – 2026-12-08
- Imported the loan application service from the `demo-local` project and renamed it to `loan-portal`
  (package `com.example.loanportal`)
- Loan application REST API: list, create, get and update at `/api/loanApplications`
- API interface and request/response models generated from `api.yml` (OpenAPI)
- MapStruct mapping; code split into controller, service, mapper and repository packages
- Unit, web layer and PostgreSQL (Testcontainers) tests; GitHub Actions build; Dockerfile; Postman collection
