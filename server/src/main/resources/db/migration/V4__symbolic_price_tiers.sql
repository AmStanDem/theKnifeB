ALTER TABLE RistorantiTheKnife
    ADD COLUMN fascia_prezzo VARCHAR(8);

UPDATE RistorantiTheKnife
SET fascia_prezzo = CASE
    WHEN prezzo_stimato THEN NULL
    WHEN prezzo_medio IS NULL THEN NULL
    WHEN prezzo_medio <= 25 THEN '€'
    WHEN prezzo_medio <= 50 THEN '€€'
    WHEN prezzo_medio <= 80 THEN '€€€'
    ELSE '€€€€'
END;

ALTER TABLE RistorantiTheKnife
    DROP COLUMN prezzo_medio,
    DROP COLUMN prezzo_stimato;

ALTER TABLE RistorantiTheKnife
    ADD CONSTRAINT chk_fascia_prezzo
        CHECK (fascia_prezzo IS NULL OR char_length(fascia_prezzo) BETWEEN 1 AND 4);
