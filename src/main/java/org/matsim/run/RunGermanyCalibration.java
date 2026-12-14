package org.matsim.run;

import org.matsim.api.core.v01.Scenario;
import org.matsim.application.MATSimApplication;
import org.matsim.core.config.Config;
import org.matsim.core.config.groups.ReplanningConfigGroup.StrategySettings;
import org.matsim.core.controler.Controler;
import org.matsim.core.controler.OutputDirectoryHierarchy.OverwriteFileSetting;
import org.matsim.core.population.PopulationUtils;
import org.matsim.core.replanning.strategies.DefaultPlanStrategiesModule.DefaultSelector;
import org.matsim.demand.CreateChoiceSet;
import picocli.CommandLine;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Score each feasible car, train and airplane plan, then draw from the scored plans. */
@CommandLine.Command(header = ":: MATSim Germany mode choice ::", mixinStandardHelpOptions = true)
public final class RunGermanyCalibration extends MATSimApplication {
	public static void main(String[] args) throws IOException {
		if (args.length > 0 && Files.isDirectory(Path.of(args[0]))) {
			var run = new ArrayList<>(List.of("run", "--config", findConfig(Path.of(args[0])).toString()));
			run.addAll(Arrays.asList(args).subList(1, args.length));
			args = run.toArray(String[]::new);
		}
		MATSimApplication.execute(RunGermanyCalibration.class, args);
	}

	private static boolean isOutputConfig(Path path) {
		String name = path.getFileName().toString();
		return name.equals("output_config.xml") || name.endsWith(".output_config.xml");
	}

	static Path findConfig(Path directory) throws IOException {
		try (var files = Files.list(directory)) {
			var saved = files.filter(RunGermanyCalibration::isOutputConfig).filter(Files::isRegularFile).toList();
			if (saved.size() == 1) return saved.getFirst();
			if (saved.size() > 1) throw new IllegalArgumentException("Select the run with --config: " + saved);
		}
		var config = directory.resolve("germanyConfig.xml");
		if (!Files.isRegularFile(config)) throw new IllegalArgumentException("No Germany or completed-run config in " + directory);
		return config;
	}

	private Path inputDirectory() {
		return Path.of(configPath).toAbsolutePath().getParent();
	}

	@Override protected Config prepareConfig(Config config) {
		var input = inputDirectory();
		if (isOutputConfig(Path.of(configPath))) {
			useSavedFiles(config, Path.of(configPath).toAbsolutePath());
		} else {
			RunGermany.configure(config, input);
		}
		config.controller().setOutputDirectory(input.resolve("Output/mode-choice").toString());
		config.controller().setFirstIteration(0);
		config.controller().setLastIteration(3);
		return config;
	}

	@Override protected void prepareScenario(Scenario scenario) {
		if (!isOutputConfig(Path.of(configPath))) RunGermany.addTransit(scenario, inputDirectory());
	}

	static void useSavedFiles(Config config, Path savedConfig) {
		// Use the same run ID prefix as the selected config, including for multi-run folders.
		var stem = savedConfig.resolveSibling(savedConfig.getFileName().toString().replace("output_config.xml", "output_"));
		config.network().setInputFile(savedFile(stem, "network"));
		config.plans().setInputFile(savedFile(stem, "plans"));
		config.transit().setTransitScheduleFile(savedFile(stem, "transitSchedule"));
		config.transit().setVehiclesFile(savedFile(stem, "transitVehicles"));
		config.vehicles().setVehiclesFile(savedFile(stem, "vehicles", "allVehicles"));
		config.facilities().setInputFile(optionalFile(stem, "facilities"));
		config.counts().setInputFile(optionalFile(stem, "counts"));
		config.households().setInputFile(optionalFile(stem, "households"));
		config.controller().setRunId(null);
		config.controller().setOverwriteFileSetting(OverwriteFileSetting.failIfDirectoryExists);
	}

	private static String savedFile(Path stem, String... names) {
		for (String name : names) {
			String file = optionalFile(stem, name);
			if (file != null) return file;
		}
		throw new IllegalArgumentException("Missing completed-run file: " + stem + names[0] + ".xml[.zst or .gz]");
	}

	private static String optionalFile(Path stem, String name) {
		for (String extension : List.of(".xml.zst", ".xml.gz", ".xml")) {
			var file = Path.of(stem + name + extension);
			if (Files.isRegularFile(file)) return file.toString();
		}
		return null;
	}

	@Override protected void prepareControler(Controler controller) {
		var scenario = controller.getScenario();
		CreateChoiceSet.retainModelledTravellers(scenario);
		var config = scenario.getConfig();
		config.replanning().setMaxAgentPlanMemorySize(3);
		config.replanning().clearStrategySettings();

		// MATSim tries unscored plans first. By iteration 3 every agent can use the logit selector.
		scenario.getPopulation().getPersons().values().stream().map(PopulationUtils::getSubpopulation).distinct()
				.forEach(group -> config.replanning().addStrategySettings(new StrategySettings()
						.setSubpopulation(group).setStrategyName(DefaultSelector.SelectExpBeta).setWeight(1)));

		CreateChoiceSet.installPlans(controller);
	}

	/** Build the same controller for an already prepared scenario. */
	public static Controler prepareController(Scenario scenario) {
		scenario.getConfig().controller().setFirstIteration(0);
		scenario.getConfig().controller().setLastIteration(3);
		var controller = new Controler(scenario);
		new RunGermanyCalibration().prepareControler(controller);
		return controller;
	}
}
