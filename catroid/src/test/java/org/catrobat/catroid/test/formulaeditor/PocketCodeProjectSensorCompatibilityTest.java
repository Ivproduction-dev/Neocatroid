/*
 * Catroid: An on-device visual programming system for Android devices
 * Copyright (C) 2010-2026 The Catrobat Team
 * (<http://developer.catrobat.org/credits>)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation, either version 3 of the
 * License, or (at your option) any later version.
 *
 * An additional term exception under section 7 of the GNU Affero
 * General Public License, version 3, is available at
 * http://developer.catrobat.org/license_additional_term
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program. If not, see <http://www.gnu.org/licenses/>.
 */
package org.catrobat.catroid.test.formulaeditor;

import org.catrobat.catroid.ProjectManager;
import org.catrobat.catroid.common.ScreenValues;
import org.catrobat.catroid.content.Project;
import org.catrobat.catroid.content.Scope;
import org.catrobat.catroid.formulaeditor.Formula;
import org.catrobat.catroid.formulaeditor.FormulaElement;
import org.catrobat.catroid.formulaeditor.InterpretationException;
import org.catrobat.catroid.formulaeditor.SensorHandler;
import org.catrobat.catroid.formulaeditor.Sensors;
import org.catrobat.catroid.test.MockUtil;
import org.catrobat.catroid.utils.Resolution;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class PocketCodeProjectSensorCompatibilityTest {
    private ProjectManager projectManager;
    private Project project;
    private Project previousProject;
    private Resolution previousResolution;
    private String previousListeningLanguage;

    @Before
    public void setUp() {
        previousResolution = ScreenValues.currentScreenResolution;
        project = new Project(MockUtil.mockContextForProject(), "sensor project");
        projectManager = ProjectManager.getInstance();
        previousProject = projectManager.getCurrentProject();
        previousListeningLanguage = SensorHandler.getListeningLanguageSensor();
        project.getXmlHeader().virtualScreenWidth = 480;
        project.getXmlHeader().virtualScreenHeight = 800;
        projectManager.setCurrentProject(project);
        ScreenValues.currentScreenResolution = new Resolution(2160, 1080);
    }

    @After
    public void tearDown() {
        projectManager.setCurrentProject(previousProject);
        ScreenValues.currentScreenResolution = previousResolution;
        SensorHandler.setListeningLanguageSensor(previousListeningLanguage);
    }

    @Test
    public void stageWidthUsesTheVirtualProjectWidth() {
        Object actual = SensorHandler.getSensorValue(Sensors.STAGE_WIDTH);

        assertEquals(480.0, actual);
    }

    @Test
    public void stageHeightUsesTheVirtualProjectHeight() {
        Object actual = SensorHandler.getSensorValue(Sensors.STAGE_HEIGHT);

        assertEquals(800.0, actual);
    }

    @Test
    public void stageFormulaUsesTheVirtualProjectWidth() throws InterpretationException {
        Formula formula = new Formula(new FormulaElement(FormulaElement.ElementType.SENSOR,
                Sensors.STAGE_WIDTH.name(), null));
        Scope scope = new Scope(project, project.getDefaultScene().getBackgroundSprite(), null);

        Double actual = formula.interpretDouble(scope);

        assertEquals(480.0, actual, 0.0);
    }

    @Test
    public void stageDimensionsDoNotNeedADeviceResolution() {
        ScreenValues.currentScreenResolution = null;

        Object actual = SensorHandler.getSensorValue(Sensors.STAGE_WIDTH);

        assertEquals(480.0, actual);
    }

    @Test
    public void stageDimensionsFollowTheCurrentProject() {
        Project nextProject = new Project(MockUtil.mockContextForProject(), "next project");
        nextProject.getXmlHeader().virtualScreenWidth = 1920;
        nextProject.getXmlHeader().virtualScreenHeight = 1200;
        projectManager.setCurrentProject(nextProject);

        Object actual = SensorHandler.getSensorValue(Sensors.STAGE_HEIGHT);

        assertEquals(1200.0, actual);
    }

    @Test
    public void stageWidthIsZeroWithoutACurrentProject() {
        projectManager.setCurrentProject(null);

        Object actual = SensorHandler.getSensorValue(Sensors.STAGE_WIDTH);

        assertEquals(0.0, actual);
    }

    @Test
    public void stageFormulaIsZeroWithoutACurrentProject() throws InterpretationException {
        projectManager.setCurrentProject(null);
        Formula formula = new Formula(new FormulaElement(FormulaElement.ElementType.SENSOR,
                Sensors.STAGE_WIDTH.name(), null));
        Scope scope = new Scope(null, project.getDefaultScene().getBackgroundSprite(), null);

        Double actual = formula.interpretDouble(scope);

        assertEquals(0.0, actual, 0.0);
    }

    @Test
    public void stageHeightIsZeroWithoutAProjectHeader() {
        project.setXmlHeader(null);

        Object actual = SensorHandler.getSensorValue(Sensors.STAGE_HEIGHT);

        assertEquals(0.0, actual);
    }

    @Test
    public void speechRecognitionLanguageIsEmptyBeforeListening() {
        SensorHandler.setListeningLanguageSensor(null);

        Object actual = SensorHandler.getSensorValue(Sensors.SPEECH_RECOGNITION_LANGUAGE);

        assertEquals("", actual);
    }

    @Test
    public void speechRecognitionLanguagePreservesTheSelectedLanguageTag() {
        SensorHandler.setListeningLanguageSensor("ru-RU");

        Object actual = SensorHandler.getSensorValue(Sensors.SPEECH_RECOGNITION_LANGUAGE);

        assertEquals("ru-RU", actual);
    }
}
