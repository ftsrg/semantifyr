/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.scoping.domain;

import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Declaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RedefinableDeclaration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.xtext.resource.ISelectable;

public class DomainMemberCollection {

    public static final DomainMemberCollection EMPTY = new DomainMemberCollection() {

        @Override
        public String toString() {
            return "EMPTY";
        }
    };

    public static DomainMemberCollection createCollection(
            DomainDeclaration domainDeclaration, RedefinitionHandler redefinitionHandler) {
        return createCollection(domainDeclaration, EMPTY, redefinitionHandler);
    }

    public static DomainMemberCollection createCollection(
            DomainDeclaration domainDeclaration,
            DomainMemberCollection parent,
            RedefinitionHandler redefinitionHandler) {
        return new InheritanceAwareDomainMemberCollection(domainDeclaration, parent, redefinitionHandler);
    }

    // Multiple inheritance is rejected by the validator; scoping follows the first supertype only.
    public static DomainMemberCollection createCollection(List<DomainMemberCollection> parents) {
        if (parents.isEmpty()) {
            return EMPTY;
        }
        return parents.getFirst();
    }

    private final List<DeclarationHolder> declarationHolders = new ArrayList<>();
    private final Map<Declaration, DeclarationHolder> redefinitions = new HashMap<>();
    private final List<Declaration> declarations;
    private final DomainMemberSelectable memberSelectable;

    private DomainMemberCollection() {
        declarations = List.of();
        memberSelectable = new DomainMemberSelectable(this);
    }

    protected DomainMemberCollection(
            DomainMemberCollection parent,
            List<? extends Declaration> members,
            RedefinitionHandler redefinitionHandler) {
        var declarationHolderMap = new HashMap<DeclarationHolder, DeclarationHolder>();

        for (var declaration : parent.declarationHolders) {
            var clonedHolder = new DeclarationHolder(declaration.getDeclaration());
            declarationHolders.add(clonedHolder);
            declarationHolderMap.put(declaration, clonedHolder);
        }

        for (var entry : parent.redefinitions.entrySet()) {
            var decl = entry.getKey();
            var holder = entry.getValue();
            var clonedHolder = declarationHolderMap.get(holder);
            redefinitions.put(decl, clonedHolder);
        }

        for (var member : members) {
            addMember(member, redefinitionHandler);
        }

        declarations = declarationHolders.stream()
                .map(DeclarationHolder::getDeclaration)
                .toList();
        memberSelectable = new DomainMemberSelectable(this);
    }

    public Declaration resolveElement(Declaration element) {
        var resolvedElement = resolveElementOrNull(element);

        if (resolvedElement == null) {
            throw new IllegalArgumentException("This domain does not have this element!");
        }

        return resolvedElement;
    }

    public Declaration resolveElementOrNull(Declaration element) {
        var redefinedHolder = redefinitions.get(element);

        if (redefinedHolder == null) {
            return null;
        }

        return redefinedHolder.getDeclaration();
    }

    public ISelectable getMemberSelectable() {
        return memberSelectable;
    }

    public List<Declaration> getDeclarations() {
        return declarations;
    }

    private void addMember(Declaration declaration, RedefinitionHandler redefinitionHandler) {
        if (declaration instanceof RedefinableDeclaration redefinableDeclaration) {
            var redefined = redefinitionHandler.getRedefinedDeclaration(redefinableDeclaration);
            if (redefined != null) {
                add(declaration, redefined);
                return;
            }
        }

        add(declaration);
    }

    private void add(Declaration declaration) {
        var declarationHolder = new DeclarationHolder(declaration);
        declarationHolders.add(declarationHolder);
        redefinitions.put(declaration, declarationHolder);
    }

    private void add(Declaration declaration, Declaration redefined) {
        var redefinedHolder = redefinitions.get(redefined);
        if (redefinedHolder == null) {
            throw new IllegalStateException("Redefined element can not be found in this collection!");
        }
        redefinedHolder.setDeclaration(declaration);
        redefinitions.put(declaration, redefinedHolder);
    }
}
