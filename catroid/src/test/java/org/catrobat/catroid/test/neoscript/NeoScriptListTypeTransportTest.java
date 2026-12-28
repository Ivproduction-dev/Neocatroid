/*
 * NeoCatroid
 * Copyright (C) 2026 The NeoCatroid Team
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 */

package org.catrobat.catroid.test.neoscript;

import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.content.Sprite;
import org.catrobat.catroid.content.StartScript;
import org.catrobat.catroid.content.actions.AddItemToUserListAction;
import org.catrobat.catroid.content.bricks.AddItemToUserListBrick;
import org.catrobat.catroid.content.bricks.UserListBrick;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.Functions;
import org.catrobat.catroid.formulaeditor.UserList;
import org.catrobat.catroid.neoscript.NeoScriptException;
import org.catrobat.catroid.neoscript.NeoScriptExporter;
import org.catrobat.catroid.neoscript.NeoScriptFile;
import org.catrobat.catroid.neoscript.NeoScriptImporter;
import org.catrobat.catroid.neoscript.NeoScriptImporter.ImportStrategy;
import org.catrobat.catroid.neoscript.NeoScriptSerializer;
import org.catrobat.catroid.test.MockUtil;
import org.catrobat.catroid.utils.lunoscript.LunoValue;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.FUNCTION;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.NUMBER;
import static org.catrobat.catroid.formulaeditor.FormulaElement.ElementType.USER_LIST;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class NeoScriptListTypeTransportTest {
    private Project project;
    private Sprite source;
    private UserList list;

    @Before
    public void setUp() {
        project = new Project(MockUtil.mockContextForProject(), "NeoScriptListTypes");
        source = target("source");
        list = new UserList("items");
        source.addUserList(list);
    }

    @Test
    public void exportXmlImportKeepsNumberAndExplicitTextForEveryImportStrategy() throws Exception {
        add(new Formula(2));
        add(new Formula("007"));
        NeoScriptFile exported = exportList();
        assertEquals(Arrays.asList("2", "007"), exported.getUserListValues().get(list.getName()));
        NeoScriptFile restored = roundTrip(exported);

        for (ImportStrategy strategy : ImportStrategy.values()) {
            Sprite target = target(strategy.name());
            NeoScriptImporter.ImportResult result =
                    NeoScriptImporter.importScripts(restored, project, target, strategy);

            assertEquals(1, result.added.size());
            UserList imported = target.getUserList(list.getName());
            assertNotSame(list, imported);
            assertSame(imported, ((UserListBrick) result.added.get(0).getBrickList().get(0)).getUserList());
            assertEquals(Arrays.asList("2", "007"), imported.getValue());
            assertNumber(2.0, item(target, 1));
            assertText("007", item(target, 2));
        }
    }

    @Test
    public void legacyXmlWithoutSnapshotsDoesNotGuessNumericStrings() throws Exception {
        add(new Formula(2));
        add(new Formula("007"));
        list.getValue().add(3.0);
        String xml = NeoScriptSerializer.serializeToString(exportList());
        assertTrue(xml.contains("<userListSnapshots>"));
        String legacyXml = xml.replaceAll("(?s)\\s*<userListSnapshots>.*?</userListSnapshots>", "");
        assertFalse(legacyXml.contains("userListSnapshots"));
        Sprite target = target("legacy");

        NeoScriptImporter.importScripts(NeoScriptSerializer.deserializeFromString(legacyXml), project, target, false);

        assertText("2", item(target, 1));
        assertText("007", item(target, 2));
        assertNumber(3.0, item(target, 3));
    }

    @Test
    public void snapshotWithoutValuesFallsBackToTheLegacyPayload() throws Exception {
        add(new Formula(2));
        add(new Formula("007"));
        String xml = NeoScriptSerializer.serializeToString(exportList());
        assertTrue(xml.contains("<values>"));
        String missingValuesXml = xml.replaceFirst("(?s)<values>.*?</values>", "");
        Sprite target = target("missingValues");

        NeoScriptImporter.importScripts(NeoScriptSerializer.deserializeFromString(missingValuesXml),
                project, target, false);

        assertText("2", item(target, 1));
        assertText("007", item(target, 2));
    }

    @Test
    public void importingSnapshotsDoesNotOverwriteExistingLocalOrGlobalLists() throws Exception {
        add(new Formula(2));
        add(new Formula("007"));
        NeoScriptFile restored = roundTrip(exportList());
        UserList global = new UserList(list.getName(), Collections.singletonList("global"));
        project.addUserList(global);

        for (ImportStrategy strategy : ImportStrategy.values()) {
            Sprite globalTarget = target("global_" + strategy);
            NeoScriptImporter.ImportResult globalResult =
                    NeoScriptImporter.importScripts(restored, project, globalTarget, strategy);
            assertNull(globalTarget.getUserList(list.getName()));
            assertSame(global, ((UserListBrick) globalResult.added.get(0).getBrickList().get(0)).getUserList());
            assertText("global", item(globalTarget, 1));

            Sprite localTarget = target("local_" + strategy);
            UserList local = new UserList(list.getName(), Collections.singletonList("local"));
            localTarget.addUserList(local);
            NeoScriptImporter.ImportResult localResult =
                    NeoScriptImporter.importScripts(restored, project, localTarget, strategy);
            assertSame(local, ((UserListBrick) localResult.added.get(0).getBrickList().get(0)).getUserList());
            assertText("local", item(localTarget, 1));
            assertEquals(Collections.singletonList("global"), global.getValue());
        }
    }

    @Test
    public void exportedSnapshotIsIndependentOfLaterSourceListChanges() throws Exception {
        add(new Formula(2));
        add(new Formula("007"));
        NeoScriptFile exported = exportList();
        list.getValue().clear();
        add(new Formula("2"));
        Sprite target = target("snapshot");

        NeoScriptImporter.importScripts(roundTrip(exported), project, target, false);

        assertNumber(2.0, item(target, 1));
        assertText("007", item(target, 2));
    }

    @Test
    public void xmlSnapshotKeepsNumericNaNSeparateFromExplicitText() throws Exception {
        add(new Formula(new FormulaElement(FUNCTION, Functions.SQRT.name(), null,
                new FormulaElement(NUMBER, "-1", null), null)));
        add(new Formula("NaN"));
        assertTrue(Double.isNaN((Double) list.getValue().get(0)));
        Sprite target = target("nonFinite");

        NeoScriptImporter.importScripts(roundTrip(exportList()), project, target, false);

        LunoValue number = item(target, 1);
        assertTrue(number instanceof LunoValue.Number);
        assertTrue(Double.isNaN(((LunoValue.Number) number).getValue()));
        assertText("NaN", item(target, 2));
    }

    @Test(expected = NeoScriptException.class)
    public void snapshotRegistrationDoesNotAllowForbiddenPayloadTypes() throws Exception {
        add(new Formula(2));
        String xml = NeoScriptSerializer.serializeToString(exportList());
        assertTrue(xml.contains("<userListSnapshot>"));
        String forbiddenXml = xml.replace("<userListSnapshot>", "<java.lang.ProcessBuilder>")
                .replace("</userListSnapshot>", "</java.lang.ProcessBuilder>");

        NeoScriptSerializer.deserializeFromString(forbiddenXml);
    }

    private Sprite target(String name) {
        Sprite sprite = new Sprite(name);
        project.getDefaultScene().addSprite(sprite);
        return sprite;
    }

    private void add(Formula formula) {
        AddItemToUserListAction action = new AddItemToUserListAction();
        action.setScope(new Scope(project, source, null));
        action.setUserList(list);
        action.setFormulaItemToAdd(formula);
        action.act(1f);
    }

    private NeoScriptFile exportList() {
        AddItemToUserListBrick brick = new AddItemToUserListBrick(new Formula(0));
        brick.setUserList(list);
        StartScript script = new StartScript();
        script.addBrick(brick);
        return NeoScriptExporter.buildFromScripts(Collections.singletonList(script), project, source);
    }

    private NeoScriptFile roundTrip(NeoScriptFile file) throws Exception {
        return NeoScriptSerializer.deserializeFromString(NeoScriptSerializer.serializeToString(file));
    }

    private LunoValue item(Sprite sprite, int index) {
        Formula formula = new Formula(new FormulaElement(FUNCTION, Functions.LIST_ITEM.name(), null,
                new FormulaElement(NUMBER, Integer.toString(index), null),
                new FormulaElement(USER_LIST, list.getName(), null)));
        return LunoValue.Companion.fromKotlin(formula.interpretObjectForLuno(new Scope(project, sprite, null)));
    }

    private void assertNumber(double expected, LunoValue value) {
        assertTrue(value instanceof LunoValue.Number);
        assertEquals(expected, ((LunoValue.Number) value).getValue(), 0.0);
    }

    private void assertText(String expected, LunoValue value) {
        assertTrue(value instanceof LunoValue.String);
        assertEquals(expected, ((LunoValue.String) value).getValue());
    }
}
