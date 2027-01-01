-- Invitations created before e-mail delivery existed (#93) were never mailed: their tokens were
-- returned to the inviter and written to the log. Accepting one now creates a verified account for
-- the invited address, so they must not stay valid. Affected people can simply be invited again.
UPDATE invitations SET status = 'CANCELLED' WHERE status = 'PENDING';
