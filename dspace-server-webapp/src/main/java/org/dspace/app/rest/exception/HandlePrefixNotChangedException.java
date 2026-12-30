/**
 * The contents of this file are subject to the license and copyright
 * detailed in the LICENSE and NOTICE files at the root of the source
 * tree and available online at
 *
 * http://www.dspace.org/license/
 */
package org.dspace.app.rest.exception;

import java.text.MessageFormat;

import org.dspace.core.Context;
import org.dspace.core.I18nUtil;

/**
 * The handle prefix cannot be changed. The message for the administrator is added to the response in
 * {@link DSpaceApiExceptionControllerAdvice#handleCustomUnprocessableEntityException}.
 */
public class HandlePrefixNotChangedException extends UnprocessableEntityException implements TranslatableException {

    private final String messageKey;
    private final Object[] arguments;

    /**
     * @param reason    last part of the message key
     * @param arguments values for the placeholders in the message
     */
    public HandlePrefixNotChangedException(String reason, Object... arguments) {
        super(MessageFormat.format(I18nUtil.getMessage(getMessageKey(reason)), arguments));
        this.messageKey = getMessageKey(reason);
        this.arguments = arguments;
    }

    private static String getMessageKey(String reason) {
        return "org.dspace.app.rest.exception.HandlePrefixNotChangedException." + reason;
    }

    @Override
    public String getMessageKey() {
        return messageKey;
    }

    @Override
    public String getLocalizedMessage(Context context) {
        return MessageFormat.format(I18nUtil.getMessage(messageKey, context), arguments);
    }
}
