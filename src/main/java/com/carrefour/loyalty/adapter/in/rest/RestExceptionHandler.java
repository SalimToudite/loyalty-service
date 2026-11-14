package com.carrefour.loyalty.adapter.in.rest;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import com.carrefour.loyalty.application.AccountNotFoundException;
import com.carrefour.loyalty.domain.InsufficientPointsException;
import com.carrefour.loyalty.domain.InvalidRedemptionException;

/**
 * Transforme les erreurs métier en réponses HTTP claires (format standard ProblemDetail, RFC 9457).
 *
 * Exemple de réponse 422 :
 * {"status":422,"title":"Unprocessable Content","detail":"Impossible de dépenser 500 points : seulement 120 disponibles"}
 */
@RestControllerAdvice
public class RestExceptionHandler {

	@ExceptionHandler(AccountNotFoundException.class)
	public ProblemDetail accountNotFound(AccountNotFoundException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
	}

	@ExceptionHandler(InvalidRedemptionException.class)
	public ProblemDetail invalidRedemption(InvalidRedemptionException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
	}

	@ExceptionHandler(InsufficientPointsException.class)
	public ProblemDetail insufficientPoints(InsufficientPointsException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
	}

	/** Deux dépenses en même temps sur le même compte : la deuxième est refusée (@Version), le client réessaie. */
	@ExceptionHandler(ObjectOptimisticLockingFailureException.class)
	public ProblemDetail concurrentUpdate(ObjectOptimisticLockingFailureException e) {
		return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
				"Le compte a été modifié en même temps par une autre opération, veuillez réessayer");
	}
}
