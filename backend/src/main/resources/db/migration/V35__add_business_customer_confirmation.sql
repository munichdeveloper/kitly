-- Nachweis der Unternehmerbestätigung und der akzeptierten Rechtstexte bei der Registrierung (kitly#96).
-- Nullable: Apps ohne diese Angaben und Bestandsbenutzer bleiben unverändert.
ALTER TABLE users ADD COLUMN business_customer_confirmed_at TIMESTAMP WITHOUT TIME ZONE;
ALTER TABLE users ADD COLUMN accepted_terms_version VARCHAR(32);

-- Dieselben Werte müssen den Schritt der E-Mail-Verifizierung überstehen.
ALTER TABLE email_verification_tokens ADD COLUMN business_customer_confirmed_at TIMESTAMP WITHOUT TIME ZONE;
ALTER TABLE email_verification_tokens ADD COLUMN accepted_terms_version VARCHAR(32);
