/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.exception;

import org.dspace.core.I18nUtil;

/**
 * An account cannot get an e-mail that already belongs to another account.
 */
public class EPersonEmailTakenException extends UnprocessableEntityException implements TranslatableException {

    public static final String MESSAGE_KEY = "org.dspace.app.rest.exception.EPersonEmailTakenException.message";

    public EPersonEmailTakenException() {
        super(I18nUtil.getMessage(MESSAGE_KEY));
    }

    @Override
    public String getMessageKey() {
        return MESSAGE_KEY;
    }
}
