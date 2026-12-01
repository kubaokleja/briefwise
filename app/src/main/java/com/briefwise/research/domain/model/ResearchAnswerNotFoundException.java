package com.briefwise.research.domain.model;

import com.briefwise.shared.domain.exception.ResourceNotFoundException;
import java.util.UUID;

/** No stored research answer has this id. */
public class ResearchAnswerNotFoundException extends ResourceNotFoundException {

    public ResearchAnswerNotFoundException(UUID id) {
        super("Research answer not found: " + id);
    }
}
