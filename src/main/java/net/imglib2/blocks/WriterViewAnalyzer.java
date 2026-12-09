/*-
 * #%L
 * ImgLib2: a general-purpose, multidimensional image processing library.
 * %%
 * Copyright (C) 2009 - 2026 Tobias Pietzsch, Stephan Preibisch, Stephan Saalfeld,
 * John Bogovic, Albert Cardona, Barry DeZonia, Christian Dietz, Jan Funke,
 * Aivar Grislis, Jonathan Hale, Grant Harris, Stefan Helfrich, Mark Hiner,
 * Martin Horn, Steffen Jaensch, Lee Kamentsky, Larry Lindsey, Melissa Linkert,
 * Mark Longair, Brian Northan, Nick Perry, Curtis Rueden, Johannes Schindelin,
 * Jean-Yves Tinevez and Michael Zinsmaier.
 * %%
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 * 
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 * 
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE
 * ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDERS OR CONTRIBUTORS BE
 * LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF
 * SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS
 * INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN
 * CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE)
 * ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF ADVISED OF THE
 * POSSIBILITY OF SUCH DAMAGE.
 * #L%
 */
package net.imglib2.blocks;

import java.util.ArrayList;
import java.util.List;
import net.imglib2.RandomAccessible;
import net.imglib2.blocks.ViewNode.ConverterViewNode;
import net.imglib2.blocks.ViewNode.DefaultViewNode;
import net.imglib2.blocks.ViewNode.ExtensionViewNode;
import net.imglib2.blocks.ViewNode.MixedTransformViewNode;
import net.imglib2.converter.read.ConvertedRandomAccessible;
import net.imglib2.converter.read.ConvertedRandomAccessibleInterval;
import net.imglib2.img.ImgView;
import net.imglib2.img.NativeImg;
import net.imglib2.img.WrappedImg;
import net.imglib2.img.array.ArrayImg;
import net.imglib2.img.cell.AbstractCellImg;
import net.imglib2.img.planar.PlanarImg;
import net.imglib2.view.fluent.RandomAccessibleView;
import net.imglib2.transform.integer.MixedTransform;
import net.imglib2.type.NativeType;
import net.imglib2.type.Type;
import net.imglib2.util.Cast;
import net.imglib2.view.ExtendedRandomAccessibleInterval;
import net.imglib2.view.IntervalView;
import net.imglib2.view.MixedTransformView;

/**
 * Analyzes a View for {@link PrimitiveBlockWriter}. This is a reduced version
 * of {@link ViewAnalyzer}: Views with converters or out-of-bounds extensions
 * are not supported.
 */
class WriterViewAnalyzer
{
	/**
	 * The target {@code RandomAccessible}, that is, the View to analyze.
	 */
	private final RandomAccessible< ? > ra;

	/**
	 * View sequence of the target {@code RandomAccessible}. The first element
	 * is the target {@code RandomAccessible} itself. The last element is the
	 * source {@code NativeImg} where the View sequence originates.
	 */
	private final List< ViewNode > nodes = new ArrayList<>();

	private final StringBuilder errorDescription = new StringBuilder();

	private WriterViewAnalyzer( final RandomAccessible< ? > ra )
	{
		this.ra = ra;
	}

	/**
	 * Check whether the pixel {@code Type} of the View is supported. All {@code
	 * NativeType}s with {@code entitiesPerPixel==1} are supported.
	 *
	 * @return {@code true}, if the view's pixel type is supported.
	 */
	private < T extends Type< T > > boolean checkViewTypeSupported()
	{
		final T type = Cast.unchecked( ra.getType() );
		if ( type instanceof NativeType
				&& ( ( NativeType ) type ).getEntitiesPerPixel().getRatio() == 1 )
		{
			return true;
		}
		else
		{
			errorDescription.append(
					"The pixel Type of the View must be a NativeType with entitiesPerPixel==1. (Found "
							+ type.getClass().getSimpleName() + ")" );
			return false;
		}
	}

	/**
	 * Deconstruct the View sequence of the target {@link #ra RandomAccessible}
	 * into a list of {@link #nodes ViewNodes}.
	 *
	 * @return {@code false}, if during the analysis a View type is encountered that can not be handled.
	 *         {@code true}, if everything went ok.
	 */
	private boolean analyze()
	{
		RandomAccessible< ? > source = ra;
		while ( source != null )
		{
			// NATIVE_IMG,
			if ( source instanceof NativeImg )
			{
				final NativeImg< ?, ? > view = ( NativeImg< ?, ? > ) source;
				nodes.add( new DefaultViewNode( ViewNode.ViewType.NATIVE_IMG, view ) );
				source = null;
			}
			// IDENTITY,
			else if ( source instanceof WrappedImg )
			{
				final WrappedImg< ? > view = ( WrappedImg< ? > ) source;
				nodes.add( new DefaultViewNode( ViewNode.ViewType.IDENTITY, source ) );
				source = view.getImg();
			}
			else if ( source instanceof ImgView )
			{
				final ImgView< ? > view = ( ImgView< ? > ) source;
				nodes.add( new DefaultViewNode( ViewNode.ViewType.IDENTITY, view ) );
				source = view.getSource();
			}
			else if ( source instanceof RandomAccessibleView )
			{
				final RandomAccessibleView< ?, ? > view = ( RandomAccessibleView< ?, ? > ) source;
				nodes.add( new DefaultViewNode( ViewNode.ViewType.IDENTITY, view ) );
				source = view.delegate();
			}
			// INTERVAL,
			else if ( source instanceof IntervalView )
			{
				final IntervalView< ? > view = ( IntervalView< ? > ) source;
				nodes.add( new DefaultViewNode( ViewNode.ViewType.INTERVAL, view ) );
				source = view.getSource();
			}
			// CONVERTER,
			else if ( source instanceof ConvertedRandomAccessible )
			{
				final ConvertedRandomAccessible< ?, ? > view = ( ConvertedRandomAccessible< ?, ? > ) source;
				nodes.add( new ConverterViewNode<>( view ) );
				source = view.getSource();
			}
			else if ( source instanceof ConvertedRandomAccessibleInterval )
			{
				final ConvertedRandomAccessibleInterval< ?, ? > view = ( ConvertedRandomAccessibleInterval< ?, ? > ) source;
				nodes.add( new ConverterViewNode<>( view ) );
				source = view.getSource();
			}
			// MIXED_TRANSFORM,
			else if ( source instanceof MixedTransformView )
			{
				final MixedTransformView< ? > view = ( MixedTransformView< ? > ) source;
				nodes.add( new MixedTransformViewNode( view ) );
				source = view.getSource();
			}
			// EXTENSION
			else if ( source instanceof ExtendedRandomAccessibleInterval )
			{
				ExtendedRandomAccessibleInterval< ?, ? > view = ( ExtendedRandomAccessibleInterval< ?, ? > ) source;
				nodes.add( new ExtensionViewNode( view ) );
				source = view.getSource();
			}
			// fallback
			else
			{
				errorDescription.append( "Cannot analyze view " + source + " of class " + source.getClass().getSimpleName() );
				return false;
			}
		}
		return true;
	}

	/**
	 * Check whether the root of the View sequence is supported. Supported roots
	 * are {@code PlanarImg}, {@code ArrayImg}, and {@code CellImg} variants.
	 *
	 * @return {@code true}, if the root is supported.
	 */
	private boolean checkRootSupported()
	{
		final ViewNode root = nodes.get( nodes.size() - 1 );
		if ( root.viewType() != ViewNode.ViewType.NATIVE_IMG )
		{
			errorDescription.append( "The root of the View sequence must be a NativeImg. (Found "
					+ root.view() + " of class " + root.view().getClass().getSimpleName() + ")" );
			return false;
		}
		if ( ( root.view() instanceof PlanarImg )
				|| ( root.view() instanceof ArrayImg )
				|| ( root.view() instanceof AbstractCellImg ) )
		{
			return true;
		}
		else
		{
			errorDescription.append(
					"The root of the View sequence must be PlanarImg, ArrayImg, or AbstractCellImg. (Found "
							+ root.view() + " of class " + root.view().getClass().getSimpleName() + ")" );
			return false;
		}
	}

	/**
	 * Check whether the pixel {@code Type} of the root of the View sequence is
	 * supported. All {@code NativeType}s with {@code entitiesPerPixel==1} are
	 * supported.
	 *
	 * @return {@code true}, if the root's pixel type is supported.
	 */
	private boolean checkRootTypeSupported()
	{
		final ViewNode root = nodes.get( nodes.size() - 1 );
		final NativeType< ? > type = ( NativeType< ? > ) ( ( NativeImg< ?, ? > ) root.view() ).createLinkedType();
		if ( type.getEntitiesPerPixel().getRatio() == 1 )
		{
			return true;
		}
		else
		{
			errorDescription.append(
					"The pixel Type of root of the View sequence must be a NativeType with entitiesPerPixel==1. (Found "
							+ type.getClass().getSimpleName() + ")" );
			return false;
		}
	}

	/**
	 * Check that there are no out-of-bounds extensions in the view sequence.
	 * <p>
	 * Writing through an extension is not supported by the fall-back either:
	 * for a constant-value extension the out-of-bounds writes would be lost,
	 * for border and mirror extensions they would land on image pixels.
	 * <p>
	 * Only the part of the view sequence that {@link #analyze()} could
	 * deconstruct is checked.
	 *
	 * @return {@code true}, if there is no out-of-bounds extension.
	 */
	private boolean checkNoExtensions()
	{
		for ( final ViewNode node : nodes )
		{
			if ( node.viewType() == ViewNode.ViewType.EXTENSION )
			{
				errorDescription.append( "Out-of-bounds extensions are not supported." );
				return false;
			}
		}
		return true;
	}

	/**
	 * Check that there are no converters in the view sequence.
	 * <p>
	 * The converters recognized by {@link #analyze()} are read-only ({@code
	 * ConvertedRandomAccessible}, {@code ConvertedRandomAccessibleInterval}):
	 * writes would be lost, so they are not supported by the fall-back
	 * either. (Read-write converters, {@code WriteConvertedRandomAccessible}
	 * etc., are not recognized and handled by the fall-back.)
	 * <p>
	 * Only the part of the view sequence that {@link #analyze()} could
	 * deconstruct is checked.
	 *
	 * @return {@code true}, if there is no converter.
	 */
	private boolean checkNoConverters()
	{
		for ( final ViewNode node : nodes )
		{
			if ( node.viewType() == ViewNode.ViewType.CONVERTER )
			{
				errorDescription.append( "Converters are not supported." );
				return false;
			}
		}
		return true;
	}

	/**
	 * The concatenated transform from the View {@link #ra RandomAccessible} to the root.
	 */
	private MixedTransform transform;

	/**
	 * Compute the concatenated {@link #transform transform} from the View
	 * {@link #ra RandomAccessible} to the root.
	 *
	 * @return {@code true}
	 */
	private boolean concatenateTransforms()
	{
		final int n = ra.numDimensions();
		transform = new MixedTransform( n, n );
		for ( ViewNode node : nodes )
		{
			if ( node.viewType() == ViewNode.ViewType.MIXED_TRANSFORM )
			{
				final MixedTransformViewNode tnode = ( MixedTransformViewNode ) node;
				transform = transform.preConcatenate( tnode.getTransformToSource() );
			}
		}
		return true;
	}

	/**
	 * Check that all View dimensions are used (mapped to some root dimension).
	 *
	 * @return {@code true}, if all View dimensions are used.
	 */
	private boolean checkNoDimensionsAdded()
	{
		// NB: Unlike for PrimitiveBlocks, this cannot be weakened by
		//     replicating hyperplanes: several View pixels would be written
		//     to the same root pixel.

		if(transform.hasFullSourceMapping())
		{
			return true;
		}
		else
		{
			errorDescription.append(
					"All View dimensions must map to a dimension of the underlying NativeImg. "
							+ "That is Views.addDimension(...) is not allowed." );
			return false;
		}
	}

	private MixedTransform permuteInvertTransform;

	private MixedTransform remainderTransform;

	/**
	 * Split {@link #transform} into
	 * <ol>
	 * <li>{@link #permuteInvertTransform}, a pure axis permutation followed by inversion of some axes, and</li>
	 * <li>{@link #remainderTransform}, a remainder transformation,</li>
	 * </ol>
	 * such that {@code remainder * permuteInvert == transform}.
	 * <p>
	 * Block writing will then first apply the inverse of {@code
	 * permuteInvertTransform} to the block, to obtain an intermediate block.
	 * Then use {@code remainderTransform} to write the intermediate block
	 * into the root {@code NativeImg}.
	 *
	 * @return {@code true}
	 */
	private boolean splitTransform()
	{
		final MixedTransform[] split = PrimitiveBlocksUtils.split( transform );
		permuteInvertTransform = split[ 0 ];
		remainderTransform = split[ 1 ];
		return true;
	}

	private < T extends NativeType< T >, R extends NativeType< R > > ViewProperties< T, R > getViewProperties()
	{
		final T viewType = Cast.unchecked( ra.getType() );
		final int viewNumDimensions = ra.numDimensions();
		final NativeImg< R, ? > root = Cast.unchecked( nodes.get( nodes.size() - 1 ).view() );
		final R rootType = root.createLinkedType();
		return new ViewProperties<>( viewType, viewNumDimensions, root, rootType, null, transform, permuteInvertTransform, null );
	}

	private < T extends NativeType< T > > FallbackProperties< T > getFallbackProperties()
	{
		final RandomAccessible< T > view = Cast.unchecked( ra );
		return new FallbackProperties<>( view.getType(), view );
	}

	public static < T extends NativeType< T >, R extends NativeType< R > > ViewPropertiesOrError< T, R > getViewProperties( RandomAccessible< T > view )
	{
		final WriterViewAnalyzer v = new WriterViewAnalyzer( view );

		// Check whether the pixel type of view is supported (NativeType with entitiesPerPixel==1)
		if ( !v.checkViewTypeSupported() )
		{
			return new ViewPropertiesOrError<>( null, null, v.errorDescription.toString() );
		}

		// Deconstruct the target view into a list of ViewNodes
		final boolean analyzed = v.analyze();

		final boolean supportsFallback =
				// Check that there is no out-of-bounds extension
				v.checkNoExtensions()

				// Check that there is no converter
				&& v.checkNoConverters();
		if ( !supportsFallback )
		{
			final String errorMessage = "The RandomAccessible " + view +
					" is not supported by PrimitiveBlockWriter. \n" +
					v.errorDescription;
			return new ViewPropertiesOrError<>( null, null, errorMessage );
		}

		final boolean fullySupported =
				analyzed

				// check whether the root of the view is supported
				// (PlanarImg, ArrayImg, CellImg)
				&& v.checkRootSupported()

				// Check whether the pixel type of the root is supported
				// (NativeType with entitiesPerPixel==1)
				&& v.checkRootTypeSupported()

				// Compute the concatenated MixedTransform
				&& v.concatenateTransforms()

				// Check that all View dimensions are used (mapped to some root dimension)
				&& v.checkNoDimensionsAdded()

				// Split concatenated transform into remainder * permuteInvert
				&& v.splitTransform();
		if ( !fullySupported )
		{
			final String errorMessage = "The RandomAccessible " + view +
					" is only supported through the fall-back implementation of PrimitiveBlockWriter. \n" +
					v.errorDescription;
			final FallbackProperties fallbackProperties = v.getFallbackProperties();
			return new ViewPropertiesOrError<>( null, fallbackProperties, errorMessage );
		}

		final ViewProperties viewProperties = v.getViewProperties();
		final FallbackProperties fallbackProperties = v.getFallbackProperties();
		return new ViewPropertiesOrError<>( viewProperties, fallbackProperties, "" );
	}
}
